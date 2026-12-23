#!/usr/bin/env bash
# EC2 시작 및 SSM 호출 시 게시된 SHA 이미지와 Compose 설정을 함께 적용한다.
set -euo pipefail

role="${1:?Usage: boot-deploy.sh app|ai}"
: "${AWS_REGION:=ap-northeast-2}"
root=/opt/tcomuse
case "$role" in
  app)
    compose_file="$root/docker-compose.app.yml"
    services=(frontend backend)
    tag_vars=(FRONTEND_IMAGE_TAG BACKEND_IMAGE_TAG)
    replace_keys='^(ECR_REGISTRY|FRONTEND_IMAGE_TAG|BACKEND_IMAGE_TAG)='
    ;;
  ai)
    compose_file="$root/docker-compose.ai.yml"
    services=(ai-engine)
    tag_vars=(AI_ENGINE_IMAGE_TAG)
    replace_keys='^(ECR_REGISTRY|AI_ENGINE_IMAGE_TAG)='
    ;;
  *)
    echo "Invalid instance role: $role" >&2
    exit 1
    ;;
esac

# SSM 배포와 기동 배포가 동시에 Compose 설정을 변경하지 않도록 잠근다.
exec 9>/var/lock/tcomuse-deploy.lock
flock -w 300 9

deploy_env="$root/.deploy.env"
applied_manifest="$root/.applied-deploy.json"
if [[ ! -f "$root/.env" ]]; then
  echo 'Deployment prerequisite missing: /opt/tcomuse/.env' >&2
  exit 1
fi

umask 077
temp_dir="$(mktemp -d "$root/.boot-deploy.XXXXXX")"
trap 'rm -rf -- "$temp_dir"' EXIT
manifest="$temp_dir/manifest.json"
next_env="$temp_dir/next.env"
next_compose="$temp_dir/next.yml"
runtime_env="$temp_dir/runtime.env"
previous_env="$temp_dir/previous.env"
previous_compose="$temp_dir/previous.yml"

aws ssm get-parameter --region "$AWS_REGION" --name "/tcomuse/deploy/$role" \
  --query 'Parameter.Value' --output text > "$manifest"

write_config() {
  local data="$1" output_compose="$2" output_env="$3" registry sha i
  jq -e '.version == 1 and (.revision | test("^[0-9a-f]{40}$")) and (.compose | type == "string" and length > 0)' "$data" >/dev/null || return 1
  registry="$(jq -er '.registry' "$data")" || return 1
  if [[ ! "$registry" =~ ^[0-9]{12}\.dkr\.ecr\.([a-z0-9-]+)\.amazonaws\.com$ || "$AWS_REGION" != "${BASH_REMATCH[1]}" ]]; then
    echo 'Invalid ECR registry in the deployment information.' >&2
    return 1
  fi
  jq -rj '.compose' "$data" > "$output_compose" || return 1
  if [[ -f "$deploy_env" ]]; then
    awk -v pattern="$replace_keys" '$0 !~ pattern' "$deploy_env" > "$output_env" || return 1
  else
    : > "$output_env" || return 1
  fi
  printf 'ECR_REGISTRY=%s\n' "$registry" >> "$output_env" || return 1
  for i in "${!services[@]}"; do
    sha="$(jq -er --arg service "${services[i]}" '.images[$service]' "$data")" || return 1
    if [[ ! "$sha" =~ ^[0-9a-f]{40}$ ]]; then
      echo "Invalid commit SHA for ${services[i]}." >&2
      return 1
    fi
    printf '%s=%s\n' "${tag_vars[i]}" "$sha" >> "$output_env" || return 1
  done
}

write_config "$manifest" "$next_compose" "$next_env"
registry="$(jq -er '.registry' "$manifest")"
revision="$(jq -er '.revision' "$manifest")"

# 마지막으로 성공한 설정을 우선 복구 기준으로 사용한다. 최초 전환 시 기존 설정을 보존한다.
rollback=false
if [[ -f "$applied_manifest" ]] && write_config "$applied_manifest" "$previous_compose" "$temp_dir/previous-tags.env"; then
  { cat "$root/.env"; printf '\n'; cat "$temp_dir/previous-tags.env"; } > "$previous_env"
  rollback=true
elif [[ -f "$deploy_env" && -f "$compose_file" ]]; then
  cp "$compose_file" "$previous_compose"
  { cat "$root/.env"; printf '\n'; cat "$deploy_env"; } > "$previous_env"
  rollback=true
fi

{ cat "$root/.env"; printf '\n'; cat "$next_env"; } > "$runtime_env"

aws ecr get-login-password --region "$AWS_REGION" \
  | docker login --username AWS --password-stdin "$registry"

docker compose --project-directory "$root" --env-file "$runtime_env" -f "$next_compose" pull "${services[@]}"
if ! docker compose --project-directory "$root" --env-file "$runtime_env" -f "$next_compose" up -d --no-deps --pull never \
  --wait --wait-timeout 180 "${services[@]}"; then
  echo 'Deployment failed; attempting to restore the previous configuration.' >&2
  if [[ "$rollback" == true ]]; then
    docker compose --project-directory "$root" --env-file "$previous_env" -f "$previous_compose" up -d --no-deps --pull never \
      --wait --wait-timeout 180 "${services[@]}" || true
  fi
  exit 1
fi

# 헬스체크를 통과한 배포 정보만 다음 복구 기준으로 보존한다.
mv "$manifest" "$applied_manifest"
mv "$next_compose" "$compose_file"
mv "$next_env" "$deploy_env"
echo "Deployment completed for $role at $revision."
