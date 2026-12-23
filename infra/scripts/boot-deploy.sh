#!/usr/bin/env bash
# EC2 시작 시 ECR latest가 가리키는 SHA 이미지를 운영 Compose에 적용한다.
set -euo pipefail

role="${1:?Usage: boot-deploy.sh app|ai}"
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
for file in "$root/.env" "$deploy_env" "$compose_file"; do
  if [[ ! -f "$file" ]]; then
    echo "Deployment prerequisite missing: $file" >&2
    exit 1
  fi
done

registry="$(sed -n 's/^ECR_REGISTRY=//p' "$deploy_env" | tail -n 1)"
if [[ ! "$registry" =~ ^[0-9]{12}\.dkr\.ecr\.([a-z0-9-]+)\.amazonaws\.com$ ]]; then
  echo 'Existing ECR registry is missing or invalid.' >&2
  exit 1
fi
region="${BASH_REMATCH[1]}"

latest_sha() {
  local repository="$1" tags tag
  local -a image_tags
  tags="$(aws ecr describe-images --region "$region" --repository-name "$repository" \
    --image-ids imageTag=latest --query 'imageDetails[0].imageTags' --output text)" || return 1
  read -r -a image_tags <<<"${tags//$'\n'/ }"
  for tag in "${image_tags[@]}"; do
    if [[ "$tag" =~ ^[0-9a-f]{40}$ ]]; then
      printf '%s\n' "$tag"
      return 0
    fi
  done
  echo "No commit SHA tag for the latest image: $repository" >&2
  return 1
}

umask 077
temp_dir="$(mktemp -d "$root/.boot-deploy.XXXXXX")"
trap 'rm -f "$temp_dir/next.env" "$temp_dir/runtime.env" "$temp_dir/previous.env"; rmdir "$temp_dir"' EXIT
next_env="$temp_dir/next.env"
runtime_env="$temp_dir/runtime.env"
previous_env="$temp_dir/previous.env"

# 모든 이미지의 SHA를 확인한 뒤에만 기존 컨테이너 변경을 시작한다.
awk -v pattern="$replace_keys" '$0 !~ pattern' "$deploy_env" > "$next_env"
printf 'ECR_REGISTRY=%s\n' "$registry" >> "$next_env"
for i in "${!services[@]}"; do
  sha="$(latest_sha "tcomuse-${services[i]}")"
  printf '%s=%s\n' "${tag_vars[i]}" "$sha" >> "$next_env"
done

{ cat "$root/.env"; printf '\n'; cat "$deploy_env"; } > "$previous_env"
{ cat "$root/.env"; printf '\n'; cat "$next_env"; } > "$runtime_env"

aws ecr get-login-password --region "$region" \
  | docker login --username AWS --password-stdin "$registry"

docker compose --env-file "$runtime_env" -f "$compose_file" pull "${services[@]}"
if ! docker compose --env-file "$runtime_env" -f "$compose_file" up -d --no-deps --pull never \
  --wait --wait-timeout 180 "${services[@]}"; then
  echo 'Boot deployment failed; attempting to restore the previous images.' >&2
  docker compose --env-file "$previous_env" -f "$compose_file" up -d --no-deps --pull never \
    --wait --wait-timeout 180 "${services[@]}" || true
  exit 1
fi

# 헬스체크를 통과한 SHA만 다음 배포의 기준으로 보존한다.
mv "$next_env" "$deploy_env"
echo "Boot deployment completed for $role."
