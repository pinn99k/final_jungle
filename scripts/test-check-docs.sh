#!/bin/sh
# 부분 커밋에서 작업 폴더와 스테이징된 문서가 달라도 커밋할 내용만 검사해야 한다.
set -eu
checker="$(git rev-parse --show-toplevel)/scripts/check-docs.sh"
repo=$(mktemp -d "${TMPDIR:-/tmp}/check-docs-test.XXXXXXXX")
trap 'rm -rf "$repo"' EXIT
cd "$repo"
git init -q
mkdir docs
touch README.md AGENTS.md docs/requirements.md docs/erd.md docs/api.md docs/architecture.md docs/adr.md docs/test-scenarios.md
echo '@AGENTS.md' > CLAUDE.md
git add .

expect_error() {
  if output=$(sh "$checker" 2>&1); then
    echo "검사가 잘못 통과했습니다. 예상한 오류는 $1입니다." >&2
    exit 1
  fi
  printf '%s\n' "$output" | grep -Fq "$1" || { echo "$output" >&2; exit 1; }
}

echo '### #136 결정' > docs/adr.md
git add docs/adr.md
: > docs/adr.md
expect_error '정한 사람'

git add docs/adr.md
echo '### #136 작성 중' > docs/adr.md
sh "$checker"

echo '[구현](scripts/example.sh)' > README.md
git add README.md
mkdir scripts
touch scripts/example.sh
expect_error '끊긴 링크'
git add scripts/example.sh
mv scripts/example.sh scripts/renamed.sh
sh "$checker"
