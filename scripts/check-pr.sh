#!/bin/sh
# PR 본문의 시나리오 번호가 실제 시험과 이어졌는지, 위험한 변경을 실제로 돌려 봤는지 검사한다. CI에서 돈다.
#   PR_TITLE="..." PR_BODY="..." sh scripts/check-pr.sh <기준 커밋>
# 본문은 누구나 쓰는 글이라 실행하지 않고 글자로만 다룬다.
# 시나리오 번호는 두 모양이다. T-218-1(이슈 번호와 순서)과 전에 붙인 T-07. T-218이나 T-218-10을 T-218-1로 읽지 않는다.
cd "$(git rev-parse --show-toplevel)" || exit 1
LC_ALL=C; export LC_ALL
fail=0
bad() { printf '✗ %s\n' "$1"; fail=1; }

# 이름이 바뀐 파일은 이전 경로도 검사해야 운영 설정이 사라진 경우를 잡을 수 있다.
changed=$(git diff --no-renames --name-only "$1"...HEAD) || exit 1

# 양식의 안내 주석(<!-- -->)을 빼고, 제목이 $1인 칸의 글만 꺼낸다
section() {
  printf '%s\n' "$PR_BODY" | tr -d '\r' | awk -v want="## $1" '
    {
      line = $0; out = ""
      while (line != "") {
        if (hidden) {
          i = index(line, "-->")
          if (!i) { line = ""; break }
          line = substr(line, i + 3); hidden = 0
        } else {
          i = index(line, "<!--")
          if (!i) { out = out line; line = ""; break }
          out = out substr(line, 1, i - 1); line = substr(line, i + 4); hidden = 1
        }
      }
      if (out ~ /^## /) { inside = (index(out, want) == 1); next }
      if (inside && out ~ /[^ \t]/) print out
    }'
}

checked=$(section "어떻게 확인했나")
written=$(section "직접 돌려 본 것")

# 번호를 뗀 뒤 결과라고 할 글만 남긴다. 비워 둔 것과 같은 말, AI 도구가 본문 끝에 붙이는 서명은 뺀다.
# "안 돌림"은 뒤에 이유가 어떤 모양으로든 붙으므로 그 말이 든 줄을 통째로 뺀다. 본 것은 다른 줄에 적는다.
results() {
  sed -E 's/(^|[^A-Za-z0-9])T-[0-9]+(-[0-9]+)?/\1/g' |
    grep -vE -e '^[-*.,:()[:space:]]*((없음|해당 없음|안 함)([-[:space:].,:(]|$)|$)' \
      -e '안[[:space:]]*돌림' \
      -e 'Generated (with|by)|^https://claude\.ai/'
}
# $1번 결과: 그 번호가 나온 줄부터 다른 번호만 나오는 줄 앞까지
result_of() {
  printf '%s\n' "$written" | awk -v id="$1" '
    /(^|[^A-Za-z0-9])T-[0-9]+/ { mine = ($0 ~ ("(^|[^A-Za-z0-9])" id "([^0-9-]|-([^0-9]|$)|$)")) }
    mine' | results
}
touched=$(printf '%s\n' "$written" | results)

# 1) 적은 번호마다 시나리오와 시험이 있어야 한다. GPT-5 같은 이름은 번호로 읽지 않는다
ids=$(printf '%s\n' "$checked" | grep -oE '(^|[^A-Za-z0-9])T-[0-9]+(-[0-9]+)?' | grep -oE 'T-[0-9]+(-[0-9]+)?' | sort -u)
for id in $ids; do
  how=$(awk -v id="$id" '
    /^```/ { fence = !fence }
    fence { next }
    /^#/ { inside = ($0 ~ ("^### " id "( |$)")); if (inside) found = 1 }
    inside && /^- 확인하는 법:/ { sub(/^- 확인하는 법:[ \t]*/, ""); text = $0 }
    END { if (found) print "있음 " text }' docs/test-scenarios.md)
  if [ -z "$how" ]; then
    bad "$id: docs/test-scenarios.md에 없는 시나리오입니다."
  elif [ "${how#있음 손으로}" != "$how" ]; then
    [ -n "$(result_of "$id")" ] || bad "$id: 손으로 확인하는 시나리오입니다. PR의 \"직접 돌려 본 것\"에 \"$id: 본 것\"을 적으세요. \"안 돌림\"이 든 줄은 세지 않습니다."
  elif ! git grep -qE "(^|[^A-Za-z0-9])$id([^0-9-]|-([^0-9]|\$)|\$)" -- backend/src/test ai-engine/tests ':(glob)frontend/src/**/*.test.ts' ':(glob)frontend/src/**/*.test.tsx'; then
    bad "$id: 이 번호를 적은 시험이 없습니다. 시험 이름이나 설명에 $id를 적으세요."
  fi
done

# 2) 기능 PR은 시나리오 없이 합치지 않는다
if [ -z "$ids" ] && [ "${PR_TITLE#feat: }" != "$PR_TITLE" ]; then
  bad "기능(feat) PR인데 \"어떻게 확인했나\"에 시나리오 번호(T-218-1)가 없습니다."
fi

# 3) 로그인, 주문, DB, 운영 배포 설정은 실제로 돌려 본 결과가 있어야 한다. 사람이 했는지 AI가 했는지는 가리지 않는다.
# 로컬 Compose는 제외하고, 운영 경로는 infra/scripts/deploy-targets.sh와 맞춘다.
risky=$(printf '%s\n' "$changed" | grep -vE '\.md$|^backend/src/test/|^ai-engine/tests/|\.test\.tsx?$' |
  grep -iE -e '^infra/(docker-compose\.(app|ai)\.yml$|nginx/|systemd/|postgres/)' \
    -e '^infra/scripts/(ssm-deploy|boot-deploy|deploy-targets|publish-deploy-manifest)\.sh$' \
    -e '^(backend|frontend|ai-engine)/Dockerfile$' \
    -e '^\.github/workflows/deploy\.yml$|^backend/src/main/resources/' \
    -e '^(backend|frontend|ai-engine)/.*(auth|login|member|security|session|order|purchase|payment|refund|stock|inventory|deal)')
if [ -n "$risky" ] && [ -z "$touched" ]; then
  bad "로그인, 주문, DB, 운영 배포 설정 중 하나가 바뀌었습니다. \"직접 돌려 본 것\"에 본 것을 적으세요. \"안 돌림\"이 든 줄은 세지 않습니다."
  printf '%s\n' "$risky" | head -5 | sed 's/^/    /'
fi

[ "$fail" = 0 ] && echo "PR 검사 통과"
exit "$fail"
