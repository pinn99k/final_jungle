#!/usr/bin/env bash
# 빌드가 성공한 서비스와 기존 서비스의 SHA를 하나의 역할별 배포 정보로 게시한다.
set -euo pipefail
: "${AWS_REGION:=ap-northeast-2}"
: "${TARGET_ROLE:?}"
: "${ECR_REGISTRY:?}"
: "${SHA:?}"

if [[ ! "$SHA" =~ ^[0-9a-f]{40}$ ]]; then
  echo 'Invalid commit SHA.' >&2
  exit 1
fi
case "$TARGET_ROLE" in
  app) compose_file=infra/docker-compose.app.yml ;;
  ai) compose_file=infra/docker-compose.ai.yml ;;
  *) echo 'Invalid target role.' >&2; exit 1 ;;
esac
parameter="/tcomuse/deploy/$TARGET_ROLE"
previous="$(aws ssm get-parameters --region "$AWS_REGION" --names "$parameter" --output json \
  | jq -r '.Parameters[0].Value // "{}"')"
previous_revision="$(jq -r '.revision // empty' <<< "$previous")"
if [[ -n "$previous_revision" && "$previous_revision" != "$SHA" ]] && git merge-base --is-ancestor "$SHA" "$previous_revision"; then
  echo 'A newer deployment is already published; refusing to replace it via an older workflow rerun.' >&2
  exit 1
fi

image_sha() {
  local service="$1" built="$2" tag
  if [[ "$built" == true ]]; then
    tag="$SHA"
  else
    tag="$(jq -r --arg service "$service" '.images[$service] // empty' <<< "$previous")"
  fi
  if [[ ! "$tag" =~ ^[0-9a-f]{40}$ ]]; then
    echo "No valid published image for $service; build the full role first." >&2
    return 1
  fi
  printf '%s\n' "$tag"
}

if [[ "$TARGET_ROLE" == app ]]; then
  frontend="$(image_sha frontend "${FRONTEND_BUILT:-false}")"
  backend="$(image_sha backend "${BACKEND_BUILT:-false}")"
  images="$(jq -cn --arg frontend "$frontend" --arg backend "$backend" '{frontend:$frontend,backend:$backend}')"
else
  ai="$(image_sha ai-engine true)"
  images="$(jq -cn --arg ai "$ai" '{"ai-engine":$ai}')"
fi

# 4 KiB까지만 저장된다. 주석만 있는 줄은 서버에 필요 없어 빼고 보낸다. 까닭은 레포의 파일에서 읽는다.
compose="$(grep -v '^[[:space:]]*#' "$compose_file")"
manifest="$(jq -cn --arg revision "$SHA" --arg registry "$ECR_REGISTRY" \
  --arg compose "$compose" --argjson images "$images" \
  '{version:1,revision:$revision,registry:$registry,compose:$compose,images:$images}')"
size="$(printf '%s' "$manifest" | LC_ALL=C wc -c | tr -d ' ')"
if (( size > 4096 )); then
  echo "Deployment manifest exceeds the 4 KiB standard parameter limit: $size bytes." >&2
  exit 1
fi

aws ssm put-parameter --region "$AWS_REGION" --name "$parameter" --type String \
  --tier Standard --overwrite --value "$manifest" --query Version --output text
echo "Published $TARGET_ROLE deployment for $SHA ($size bytes)."
