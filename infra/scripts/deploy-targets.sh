#!/usr/bin/env bash
# 마지막으로 성공적으로 게시한 운영 배포 정보 이후의 변경을 감지한다.
set -euo pipefail
: "${AWS_REGION:=ap-northeast-2}"
: "${EVENT_NAME:?}"
: "${SHA:?}"
: "${GITHUB_OUTPUT:?}"
TARGET="${TARGET:-all}"

frontend=false
backend=false
ai=false
if [[ "$EVENT_NAME" == schedule ]]; then
  today="$(TZ=Asia/Seoul date +%F)"
  if [[ "$today" < 2026-12-24 || "$today" > 2027-01-24 ]]; then
    printf 'frontend=false\nbackend=false\nai=false\n' >> "$GITHUB_OUTPUT"
    exit 0
  fi
fi

parameters="$(aws ssm get-parameters --region "$AWS_REGION" \
  --names /tcomuse/deploy/app /tcomuse/deploy/ai --output json)"

revision_for() {
  jq -r --arg name "/tcomuse/deploy/$1" \
    '[.Parameters[] | select(.Name == $name) | (.Value | fromjson).revision][0] // empty' <<< "$parameters"
}

changes_since() {
  local revision="$1"
  if [[ -z "$revision" ]] || ! git cat-file -e "$revision^{commit}" 2>/dev/null; then
    # 초기 설치 또는 조회할 수 없는 기준 커밋은 전체 빌드로 복구한다.
    echo infra/scripts/deploy-targets.sh
  elif [[ "$revision" != "$SHA" ]] && git merge-base --is-ancestor "$SHA" "$revision"; then
    # 오래된 실행의 재시도로 이미 게시한 최신 배포 정보를 되돌리지 않는다.
    return 2
  elif ! git merge-base --is-ancestor "$revision" "$SHA"; then
    echo infra/scripts/deploy-targets.sh
  else
    git diff --name-only "$revision" "$SHA"
  fi
}

has() {
  if grep -qE "$1" <<< "$files"; then
    echo true
  else
    echo false
  fi
}

shared='infra/(scripts/(ssm-deploy|boot-deploy|deploy-targets|publish-deploy-manifest)\.sh|systemd/tcomuse-boot-deploy@\.service)$'
if [[ "$EVENT_NAME" != workflow_dispatch || "$TARGET" != ai-engine ]]; then
  app_revision="$(revision_for app)"
  if files="$(changes_since "$app_revision")"; then
    frontend="$(has "^(frontend/|infra/nginx/|infra/docker-compose\.app\.yml|$shared)")"
    backend="$(has "^(backend/|infra/docker-compose\.app\.yml|$shared)")"
    if [[ "$EVENT_NAME" == schedule || ( "$EVENT_NAME" == workflow_dispatch && "$TARGET" == all ) ]]; then
      frontend=true
      backend=true
    elif [[ "$EVENT_NAME" == workflow_dispatch ]]; then
      if [[ "$TARGET" == frontend ]]; then frontend=true; fi
      if [[ "$TARGET" == backend ]]; then backend=true; fi
    fi
  elif [[ "$?" != 2 ]]; then
    exit 1
  fi
fi

if [[ "$EVENT_NAME" != workflow_dispatch || "$TARGET" == all || "$TARGET" == ai-engine ]]; then
  ai_revision="$(revision_for ai)"
  if files="$(changes_since "$ai_revision")"; then
    ai="$(has "^(ai-engine/|infra/docker-compose\.ai\.yml|$shared)")"
    if [[ "$EVENT_NAME" == schedule || "$EVENT_NAME" == workflow_dispatch ]]; then ai=true; fi
  elif [[ "$?" != 2 ]]; then
    exit 1
  fi
fi

printf 'frontend=%s\nbackend=%s\nai=%s\n' "$frontend" "$backend" "$ai" >> "$GITHUB_OUTPUT"
