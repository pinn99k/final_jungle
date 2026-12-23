#!/usr/bin/env bash
# AWS SSM Run Command를 통해 태그(Project=tcomuse, Role=app|ai)가 일치하는 EC2에
# 운영 Compose 파일을 동기화하고 지정 서비스만 롤링 배포·헬스체크한다.
set -euo pipefail

: "${AWS_REGION:=ap-northeast-2}"
: "${ECR_REGISTRY:?ECR_REGISTRY is required}"
: "${TARGET_ROLE:?TARGET_ROLE is required (app|ai)}"
: "${SERVICE_NAME:?SERVICE_NAME is required}"
: "${TAG_VAR:?TAG_VAR is required}"
: "${IMAGE_TAG:?IMAGE_TAG is required}"
: "${COMPOSE_FILE:?COMPOSE_FILE is required}"
: "${HEALTHCHECK_CMD:?HEALTHCHECK_CMD is required}"

if [[ ! "$TARGET_ROLE" =~ ^(app|ai)$ ]]; then
  echo "Invalid TARGET_ROLE: $TARGET_ROLE" >&2
  exit 1
fi
if [[ ! "$SERVICE_NAME" =~ ^[a-z0-9-]+$ ]]; then
  echo "Invalid SERVICE_NAME: $SERVICE_NAME" >&2
  exit 1
fi
if [[ ! "$TAG_VAR" =~ ^[A-Z0-9_]+$ ]]; then
  echo "Invalid TAG_VAR: $TAG_VAR" >&2
  exit 1
fi
if [[ ! "$IMAGE_TAG" =~ ^[a-zA-Z0-9._-]+$ ]]; then
  echo "Invalid IMAGE_TAG: $IMAGE_TAG" >&2
  exit 1
fi
if [[ "$HEALTHCHECK_CMD" == *"'"* ]]; then
  echo "HEALTHCHECK_CMD must not contain single quotes" >&2
  exit 1
fi
if [[ ! -f "$COMPOSE_FILE" ]]; then
  echo "Compose file not found: $COMPOSE_FILE" >&2
  exit 1
fi

COMPOSE_BASENAME="$(basename "$COMPOSE_FILE")"
COMPOSE_B64="$(base64 < "$COMPOSE_FILE" | tr -d '\n')"
INFRA_DIR="$(cd "$(dirname "$0")/.." && pwd)"
BOOT_DEPLOY_B64="$(base64 < "$INFRA_DIR/scripts/boot-deploy.sh" | tr -d '\n')"
BOOT_UNIT_B64="$(base64 < "$INFRA_DIR/systemd/tcomuse-boot-deploy@.service" | tr -d '\n')"

read -r -d '' REMOTE_SCRIPT <<EOF || true
set -euo pipefail

mkdir -p /opt/tcomuse /var/lock
exec 9>/var/lock/tcomuse-deploy.lock
flock -w 300 9

touch /opt/tcomuse/.env /opt/tcomuse/.deploy.env
chmod 600 /opt/tcomuse/.env /opt/tcomuse/.deploy.env

printf '%s' '${COMPOSE_B64}' | base64 -d > "/opt/tcomuse/${COMPOSE_BASENAME}.tmp"
mv "/opt/tcomuse/${COMPOSE_BASENAME}.tmp" "/opt/tcomuse/${COMPOSE_BASENAME}"

update_env_var() {
  local key="\$1"
  local value="\$2"
  (grep -v "^\${key}=" /opt/tcomuse/.deploy.env || true) > /opt/tcomuse/.deploy.env.tmp
  printf '%s=%s\n' "\$key" "\$value" >> /opt/tcomuse/.deploy.env.tmp
  mv /opt/tcomuse/.deploy.env.tmp /opt/tcomuse/.deploy.env
  chmod 600 /opt/tcomuse/.deploy.env
}

update_env_var "ECR_REGISTRY" "${ECR_REGISTRY}"
update_env_var "${TAG_VAR}" "${IMAGE_TAG}"

RUNTIME_ENV="/opt/tcomuse/.runtime.env"
trap 'rm -f "\$RUNTIME_ENV"' EXIT
cat /opt/tcomuse/.env /opt/tcomuse/.deploy.env > "\$RUNTIME_ENV"
chmod 600 "\$RUNTIME_ENV"

aws ecr get-login-password --region "${AWS_REGION}" \
  | docker login --username AWS --password-stdin "${ECR_REGISTRY}"

docker compose --env-file "\$RUNTIME_ENV" -f "/opt/tcomuse/${COMPOSE_BASENAME}" pull "${SERVICE_NAME}"
docker compose --env-file "\$RUNTIME_ENV" -f "/opt/tcomuse/${COMPOSE_BASENAME}" up -d --no-deps --force-recreate "${SERVICE_NAME}"

ok=false
for i in \$(seq 1 30); do
  if bash -c '${HEALTHCHECK_CMD}'; then
    ok=true
    break
  fi
  sleep 2
done

if [ "\$ok" != "true" ]; then
  echo "Healthcheck failed for ${SERVICE_NAME}" >&2
  # 이 출력은 Public 레포의 Actions 로그에 공개되므로 앱 로그를 싣지 않는다.
  echo "Check on the instance via SSM Session Manager: docker logs --tail 50 tcomuse-${SERVICE_NAME}" >&2
  exit 1
fi

# 다음 EC2 기동부터 ECR 최신 이미지를 적용한다. 현재 배포 중에는 실행하지 않는다.
printf '%s' '${BOOT_DEPLOY_B64}' | base64 -d > /opt/tcomuse/boot-deploy.sh.tmp
chmod 700 /opt/tcomuse/boot-deploy.sh.tmp
mv /opt/tcomuse/boot-deploy.sh.tmp /opt/tcomuse/boot-deploy.sh
printf '%s' '${BOOT_UNIT_B64}' | base64 -d > /etc/systemd/system/tcomuse-boot-deploy@.service.tmp
chmod 644 /etc/systemd/system/tcomuse-boot-deploy@.service.tmp
mv /etc/systemd/system/tcomuse-boot-deploy@.service.tmp /etc/systemd/system/tcomuse-boot-deploy@.service
systemctl daemon-reload
systemctl enable "tcomuse-boot-deploy@${TARGET_ROLE}.service"
systemctl is-enabled "tcomuse-boot-deploy@${TARGET_ROLE}.service"

docker image prune -f >/dev/null || true
echo "Deployed ${SERVICE_NAME}:${IMAGE_TAG} successfully on \$(hostname)"
EOF

PARAMS_JSON="$(jq -cn --arg cmd "$REMOTE_SCRIPT" '{commands: [$cmd]}')"

echo "Sending SSM deploy command for ${SERVICE_NAME}:${IMAGE_TAG} (Role=${TARGET_ROLE})..."
CMD_ID="$(aws ssm send-command \
  --region "$AWS_REGION" \
  --document-name "AWS-RunShellScript" \
  --targets "Key=tag:Project,Values=tcomuse" "Key=tag:Role,Values=${TARGET_ROLE}" \
  --max-concurrency "1" \
  --max-errors "0" \
  --timeout-seconds 300 \
  --comment "Deploy ${SERVICE_NAME}:${IMAGE_TAG}" \
  --parameters "$PARAMS_JSON" \
  --query "Command.CommandId" \
  --output text)"

echo "SSM CommandId: ${CMD_ID}"

while true; do
  STATUS="$(aws ssm list-commands \
    --region "$AWS_REGION" \
    --command-id "$CMD_ID" \
    --query "Commands[0].Status" \
    --output text)"
  case "$STATUS" in
    Pending|InProgress|Delayed)
      sleep 5
      ;;
    *)
      break
      ;;
  esac
done

TARGET_COUNT="$(aws ssm list-commands \
  --region "$AWS_REGION" \
  --command-id "$CMD_ID" \
  --query "Commands[0].TargetCount" \
  --output text)"

echo "SSM Final Status: ${STATUS} (TargetCount=${TARGET_COUNT})"

aws ssm list-command-invocations \
  --region "$AWS_REGION" \
  --command-id "$CMD_ID" \
  --details \
  --query "CommandInvocations[].{InstanceId:InstanceId,Status:Status,Stdout:CommandPlugins[0].Output,Stderr:CommandPlugins[0].StandardErrorContent}" \
  --output json

if [[ "$TARGET_COUNT" == "0" ]]; then
  echo "No online EC2 instances matched tags Project=tcomuse, Role=${TARGET_ROLE}." >&2
  exit 1
fi

if [[ "$STATUS" != "Success" ]]; then
  echo "SSM deployment failed with status: ${STATUS}" >&2
  exit 1
fi
