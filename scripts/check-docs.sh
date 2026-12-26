#!/bin/sh
# 문서 9종과 정해진 폴더만 있는지 검사한다. 커밋할 때와 PR에서 돈다.
#   sh scripts/check-docs.sh            커밋할 파일을 검사
#   sh scripts/check-docs.sh <커밋>     그 커밋 뒤로 바뀐 것을 검사 (CI)
# 목록은 팀이 합의한 뒤에만 AGENTS.md 3장과 함께 고친다.
DOCS="README.md docs/requirements.md docs/design.md docs/erd.md docs/api.md docs/architecture.md docs/adr.md docs/test-scenarios.md"
DIRS=".agents .codex .githooks .github ai-engine backend docs frontend infra scripts 가이드"
APPS="backend frontend ai-engine infra"

cd "$(git rev-parse --show-toplevel)" || exit 1
# 한글을 바이트로 다뤄 운영체제가 달라도 같은 결과가 나오게 한다
LC_ALL=C; export LC_ALL
fail=0
bad() { printf '✗ %s\n' "$1"; fail=1; }

# 1) 목록에 없는 문서와 맨 위 폴더
extra=$(git -c core.quotepath=off ls-files | awk -v docs="$DOCS .github/pull_request_template.md" -v dirs="$DIRS" -v apps="$APPS" '
  BEGIN {
    n = split(docs, d, " "); for (i = 1; i <= n; i++) ok[d[i]] = 1
    n = split(dirs, t, " "); for (i = 1; i <= n; i++) top[t[i]] = 1
    n = split("AGENTS.md CLAUDE.md", g, " ")
    m = split(apps, a, " ")
    for (i = 1; i <= n; i++) { ok[g[i]] = 1; for (j = 1; j <= m; j++) ok[a[j] "/" g[i]] = 1 }
  }
  {
    s = index($0, "/"); dir = substr($0, 1, s - 1)
    if (s && !(dir in top) && !(dir in seen)) { seen[dir] = 1; print "새 폴더: " dir "/" }
    if ($0 in ok || $0 ~ /^\.agents\/skills\//) next
    # 정글 과제 안내 원문 00~10만 둔다. 폴더를 통째로 열면 다른 문서가 이리로 들어온다
    if ($0 ~ /^가이드\/(0[0-9]|10) [^\/]*\.md$/) next
    if ($0 ~ /(^|\/)(requirements[^\/]*|robots)\.txt$/ && $0 !~ /^docs\//) next
    if ($0 ~ /^docs\// || tolower($0) ~ /\.(md|mdx|txt|rst|adoc|pdf|docx?|pptx?|xlsx?|hwpx?)$/) print "목록에 없는 문서: " $0
  }')
if [ -n "$extra" ]; then
  printf '%s\n' "$extra" | sed 's/^/✗ /'
  echo "  기술 결정은 docs/adr.md에 한 칸, API는 docs/api.md에 한 절로 더하세요."
  echo "  회의록·조사·발표 자료는 레포에 두지 않습니다. (AGENTS.md 3장)"
  fail=1
fi

# 파일 목록과 본문, 상대 링크의 대상까지 같은 버전에서 검사한다.
# CI는 체크아웃한 PR을 쓰고, 로컬은 부분 커밋에 포함된 내용만 임시 폴더에 꺼낸다.
markdown=$(git -c core.quotepath=off ls-files -- '*.md' ':!.agents') || exit 1
if [ -n "$1" ]; then
  changed=$(git diff --name-only "$1"...HEAD) || exit 1
else
  changed=$(git diff --cached --name-only) || exit 1
  snapshot=$(mktemp -d "${TMPDIR:-/tmp}/check-docs.XXXXXXXX") || exit 1
  trap 'rm -rf "$snapshot"' EXIT
  git checkout-index --all --prefix="$snapshot/" || exit 1
  cd "$snapshot" || exit 1
fi

# 2) 9종이 모두 있고, 규칙 파일이 짧고, 문서 안의 링크가 살아 있는지
for f in $DOCS AGENTS.md; do [ -f "$f" ] || bad "문서가 없습니다: $f"; done
for d in . $APPS; do
  [ -d "$d" ] || continue
  f=${d#.}; f=${f:+$f/}
  if [ ! -f "${f}AGENTS.md" ]; then bad "규칙 파일이 없습니다: ${f}AGENTS.md"; continue; fi
  text=; [ -f "${f}CLAUDE.md" ] && text=$(tr -d '\r' < "${f}CLAUDE.md")
  [ "$text" = "@AGENTS.md" ] || bad "${f}CLAUDE.md에는 @AGENTS.md 한 줄만 둡니다."
  max=40; [ "$d" = . ] && max=150
  n=$(awk 'END { print NR }' "${f}AGENTS.md")
  [ "$n" -le "$max" ] || bad "${f}AGENTS.md가 ${n}줄입니다. ${max}줄까지만 둡니다."
done
broken=$(printf '%s\n' "$markdown" | while IFS= read -r f; do
  [ -f "$f" ] || continue
  # macOS 기본 /bin/sh(Bash 3.2)는 $(...) 안의 case 패턴을 파싱하지 못해 if로 분기한다
  if [ "${f#*/}" != "$f" ]; then dir=${f%/*}; else dir=.; fi
  awk '
    /^```/ { fence = !fence }
    !fence {
      s = $0
      while (match(s, /\]\([^) ]+/)) {
        link = substr(s, RSTART + 2, RLENGTH - 2); s = substr(s, RSTART + RLENGTH)
        sub(/#.*/, "", link)
        if (link != "" && link !~ /^(https?|mailto):/) print link
      }
    }' "$f" |
    while IFS= read -r link; do [ -e "$dir/$link" ] || echo "✗ 끊긴 링크: $f 안의 $link"; done
done)
if [ -n "$broken" ]; then printf '%s\n' "$broken"; fail=1; fi

# 3) 정한 기록에 사람 이름, 이유, 버린 방법이 있는지
if [ -f docs/adr.md ]; then
  adr=$(awk '
    function need(k) { if (v[k] == "") print "✗ docs/adr.md " title ": \"" k "\" 칸이 비었습니다." }
    function finish() {
      if (title == "") return
      if (v["상태"] !~ /^(확정|임시|바뀜)/) print "✗ docs/adr.md " title ": 상태는 확정, 임시, 바뀜 가운데 하나입니다."
      need("날짜"); need("정한 사람"); need("고른 것"); need("이유"); need("다시 볼 때")
      if (v["상태"] ~ /^확정/) { need("장면"); need("버린 것"); need("대가") }
      if (tolower(v["정한 사람"]) ~ /(claude|codex|gpt|gemini|copilot|cursor|(^|[^a-z])ai([^a-z]|$)|에이전트)/)
        print "✗ docs/adr.md " title ": 정한 사람에는 팀원 이름을 적습니다. AI는 정하지 않습니다."
      title = ""
    }
    /^```/ { fence = !fence }
    fence { next }
    /^#/ { finish() }
    /^### / {
      title = substr($0, 5); split("", v)
      if (title !~ /^#[0-9]+ /) print "✗ docs/adr.md " title ": 제목은 \"#이슈번호 정한 것\"으로 씁니다."
      id = title; sub(/ .*/, "", id)
      if (id in seen) print "✗ docs/adr.md: " id "이 두 번 있습니다."
      seen[id] = 1; next
    }
    title != "" && /^- [^:]+:/ {
      k = substr($0, 3, index($0, ":") - 3); val = substr($0, index($0, ":") + 1)
      gsub(/^[ \t]+|[ \t\r]+$/, "", val); v[k] = val
    }
    END { finish() }
  ' docs/adr.md)
  if [ -n "$adr" ]; then printf '%s\n' "$adr"; fail=1; fi
fi

# 4) 기술 스택이나 서버 설정이 바뀌었는데 결정 기록이 그대로면 알린다. 버전만 올릴 때도 있어 막지는 않는다.
if ! printf '%s\n' "$changed" | grep -qx 'docs/adr.md'; then
  printf '%s\n' "$changed" |
    grep -E '^(frontend/package\.json|backend/build\.gradle\.kts|backend/src/main/resources/db/migration/.+|ai-engine/requirements\.txt|infra/docker-compose.*\.yml|infra/nginx/.+|\.github/workflows/deploy\.yml)$' |
    while IFS= read -r f; do
      msg="구조나 기술 스택 파일이 바뀌었습니다. 사람이 정한 결정이 docs/adr.md에 있는지 확인하세요. (AGENTS.md 4장)"
      if [ -n "$GITHUB_ACTIONS" ]; then echo "::warning file=$f,line=1::$msg"; else echo "! $f: $msg"; fi
    done
fi

[ "$fail" = 0 ] && echo "문서 검사 통과"
exit "$fail"
