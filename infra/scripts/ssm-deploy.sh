#!/usr/bin/env bash
# 게시한 역할별 배포 정보를 현재 실행 중인 EC2에 적용하고 기동 서비스를 등록한다.
set -euo pipefail
: "${AWS_REGION:=ap-northeast-2}"
: "${TARGET_ROLE:?TARGET_ROLE is required (app|ai)}"

if [[ ! "$TARGET_ROLE" =~ ^(app|ai)$ || ! "$AWS_REGION" =~ ^[a-z0-9-]+$ ]]; then
  echo 'Invalid deployment target or region.' >&2
  exit 1
fi

running_instances="$(aws ec2 describe-instances --region "$AWS_REGION" \
  --filters 'Name=tag:Project,Values=tcomuse' "Name=tag:Role,Values=$TARGET_ROLE" \
    'Name=instance-state-name,Values=running' \
  --query 'Reservations[].Instances[].InstanceId' --output text)"
if [[ -z "$running_instances" || "$running_instances" == None ]]; then
  echo "No running EC2 for $TARGET_ROLE; the published deployment is pending until boot."
  printf 'deployed=false\n' >> "$GITHUB_OUTPUT"
  exit 0
fi

read -r -a running_ids <<< "${running_instances//$'\n'/ }"
instance_filter="$(IFS=,; echo "${running_ids[*]}")"
online_ids=()
for i in {1..12}; do
  online="$(aws ssm describe-instance-information --region "$AWS_REGION" \
    --filters "Key=InstanceIds,Values=$instance_filter" \
    --query 'InstanceInformationList[?PingStatus==`Online`].InstanceId' --output text)"
  if [[ "$online" == None ]]; then online=""; fi
  read -r -a online_ids <<< "${online//$'\n'/ }"
  if [[ "${#online_ids[@]}" -eq "${#running_ids[@]}" ]]; then break; fi
  sleep 10
done
if ((${#online_ids[@]} == 0)); then
  echo "Running EC2 for $TARGET_ROLE did not register with SSM; deployment information is saved." >&2
  exit 1
fi

INFRA_DIR="$(cd "$(dirname "$0")/.." && pwd)"
BOOT_DEPLOY_B64="$(base64 < "$INFRA_DIR/scripts/boot-deploy.sh" | tr -d '\n')"
BOOT_UNIT_B64="$(base64 < "$INFRA_DIR/systemd/tcomuse-boot-deploy@.service" | tr -d '\n')"
read -r -d '' REMOTE_SCRIPT <<EOF || true
set -euo pipefail
umask 077
mkdir -p /opt/tcomuse /var/lock
exec 9>/var/lock/tcomuse-deploy.lock
flock -w 300 9

printf '%s' '${BOOT_DEPLOY_B64}' | base64 -d > /opt/tcomuse/boot-deploy.sh.tmp
chmod 700 /opt/tcomuse/boot-deploy.sh.tmp
mv /opt/tcomuse/boot-deploy.sh.tmp /opt/tcomuse/boot-deploy.sh
printf '%s' '${BOOT_UNIT_B64}' | base64 -d > /etc/systemd/system/tcomuse-boot-deploy@.service.tmp
chmod 644 /etc/systemd/system/tcomuse-boot-deploy@.service.tmp
mv /etc/systemd/system/tcomuse-boot-deploy@.service.tmp /etc/systemd/system/tcomuse-boot-deploy@.service
printf 'AWS_REGION=%s\n' '${AWS_REGION}' > /opt/tcomuse/.boot-deploy-config.tmp
mv /opt/tcomuse/.boot-deploy-config.tmp /opt/tcomuse/.boot-deploy-config
systemctl daemon-reload
systemctl enable "tcomuse-boot-deploy@${TARGET_ROLE}.service"
systemctl is-enabled "tcomuse-boot-deploy@${TARGET_ROLE}.service"

# boot-deploy.sh가 같은 잠금을 다시 잡으므로, 부르기 전에 풀어야 서로 기다리지 않는다.
flock -u 9
exec 9>&-
systemctl start docker.service
AWS_REGION='${AWS_REGION}' /opt/tcomuse/boot-deploy.sh '${TARGET_ROLE}'
EOF

PARAMS_JSON="$(jq -cn --arg cmd "$REMOTE_SCRIPT" '{commands: [$cmd],executionTimeout:["1200"]}')"
CMD_ID="$(aws ssm send-command \
  --region "$AWS_REGION" \
  --document-name AWS-RunShellScript \
  --instance-ids "${online_ids[@]}" \
  --max-concurrency 1 \
  --max-errors 0 \
  --timeout-seconds 300 \
  --comment "Apply TCOMUSE $TARGET_ROLE deployment" \
  --parameters "$PARAMS_JSON" \
  --query 'Command.CommandId' --output text)"
echo "SSM CommandId: $CMD_ID"

while true; do
  STATUS="$(aws ssm list-commands --region "$AWS_REGION" --command-id "$CMD_ID" \
    --query 'Commands[0].Status' --output text)"
  case "$STATUS" in
    Pending|InProgress|Delayed) sleep 5 ;;
    *) break ;;
  esac
done

INVOCATIONS="$(aws ssm list-command-invocations --region "$AWS_REGION" --command-id "$CMD_ID" --details \
  --query 'CommandInvocations[].{InstanceId:InstanceId,Status:Status,Stdout:CommandPlugins[0].Output,Stderr:CommandPlugins[0].StandardErrorContent}' --output json)"
printf '%s\n' "$INVOCATIONS"
if [[ "$STATUS" != Success ]] || ! jq -e --argjson expected "${#online_ids[@]}" \
  'length == $expected and all(.[]; .Status == "Success")' <<< "$INVOCATIONS" >/dev/null; then
  echo 'SSM deployment did not succeed on every target.' >&2
  exit 1
fi
if [[ "${#online_ids[@]}" != "${#running_ids[@]}" ]]; then
  echo 'A running EC2 was not reachable through SSM; its deployment is still pending.' >&2
  exit 1
fi
printf 'deployed=true\n' >> "$GITHUB_OUTPUT"
