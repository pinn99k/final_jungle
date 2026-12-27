#!/bin/sh
# check-pr.sh가 막아야 할 PR을 막고, 멀쩡한 PR은 통과시키는지 임시 레포에서 확인한다.
set -eu
checker="$(git rev-parse --show-toplevel)/scripts/check-pr.sh"
repo=$(mktemp -d "${TMPDIR:-/tmp}/check-pr-test.XXXXXXXX")
trap 'rm -rf "$repo"' EXIT
cd "$repo"
git init -q
git config user.name test
git config user.email test@example.com
git config diff.renames true
mkdir -p docs infra backend/src/test backend/src/main/order backend/src/main/resources ai-engine/tests frontend/src
cat > docs/test-scenarios.md <<'DOC'
```text
### T-90 적는 법의 예시
- 확인하는 법: 자동
```
### T-01 시험이 있다
- 확인하는 법: 자동 (OrderTest)
### T-02 시험이 없다
- 확인하는 법: 자동
### T-03 사람이 본다
- 확인하는 법: 손으로
### T-04 사람이 또 본다
- 확인하는 법: 손으로
### T-05 시험에는 이슈 번호 모양만 있다
- 확인하는 법: 자동
### T-218-1 이슈 번호로 적은 시험이 있다
- 확인하는 법: 자동 (OrderTest)
### T-218-2 이슈 번호로 적은 것을 사람이 본다
- 확인하는 법: 손으로
### T-06 시험 이름을 붙임표로 이었다
- 확인하는 법: 자동
### T-218-3 비슷한 번호의 시험만 있다
- 확인하는 법: 자동
DOC
echo '@DisplayName("T-01 재고") // T-020, GPT-02, T-05-1, T-218-1, T-218-30, T-06-재고' > backend/src/test/OrderTest.java
echo 'T-02' > frontend/src/App.tsx
echo 'FROM scratch' > backend/Dockerfile
git add .
git commit -qm base
base=$(git rev-parse HEAD)

# change <파일>: 기준 커밋에서 그 파일만 바꾼 PR을 만든다
change() {
  git reset -q --hard "$base"
  mkdir -p "$(dirname "$1")"
  echo x >> "$1"
  git add .
  git commit -qm change
}
run() { output=$(PR_TITLE="$1" PR_BODY="$2" sh "$checker" "$base" 2>&1); }
blocked() {
  if run "$2" "$3"; then echo "막아야 하는데 통과했습니다: $1" >&2; exit 1; fi
  printf '%s\n' "$output" | grep -Fq "$1" || { echo "다른 이유로 막혔습니다: $output" >&2; exit 1; }
}
passed() { run "$1" "$2" || { echo "통과해야 하는데 막혔습니다: $output" >&2; exit 1; }; }
# GitHub 화면에서 쓴 본문은 줄 끝에 \r이 붙어 온다
windows() { awk '{ printf "%s\r\n", $0 }'; }
body() { printf '## 어떻게 확인했나\n%s\n\n## 직접 돌려 본 것\n%s\n\n## 리뷰어가 볼 곳\n끝\n' "$1" "$2"; }

git mv backend/Dockerfile backend/Dockerfile.prod
git commit -qm rename
blocked '바뀌었습니다' 'fix: 설정' "$(body '' '')"
for none in 'Docker 빌드: 안 돌림, 환경 미구성' 'Docker 빌드: 안 돌림 (환경 미구성)' 'Docker 빌드: 안 돌림 - 환경 미구성' 'Docker 빌드: 안돌림. 환경 미구성'; do
  blocked '바뀌었습니다' 'fix: 설정' "$(body '' "$none")"
done
passed 'fix: 설정' "$(body '' '담당자가 docker build -f backend/Dockerfile.prod backend 실행, 성공')"

change frontend/src/App.tsx
passed 'feat: 재고' "$(body 'T-01 통과' '')"
passed 'feat: 재고' "$(body 'T-01 통과' '' | windows)"
passed 'fix: 문구' "$(body '안 돌림' '')"
passed 'fix: 문구' "$(body 'GPT-5로 리뷰함' '')"
# 이슈 번호로 적은 것과 전에 붙인 것을 모두 읽고, 서로 섞지 않는다
passed 'feat: 재고' "$(body 'T-218-1 통과' '')"
passed 'feat: 재고' "$(body 'T-01, T-218-1: 통과' '' | windows)"
passed 'feat: 재고' "$(body 'T-218-1- 통과' '')"
passed 'feat: 손동작' "$(body 'T-218-2' '- **T-218-2** 손을 들자 넘어감')"
passed 'feat: 손동작' "$(body 'T-03, T-218-2' 'T-218-2
- 두 창에서 함께 넘어감
T-03
- 손을 들자 넘어감')"
passed 'feat: 재고' "$(body 'T-06' '')"
passed 'feat: 손동작' "$(body 'T-218-2' 'T-218-2-아이폰에서 넘어감')"
blocked 'T-218-10: docs' 'fix: 재고' "$(body 'T-218-10' '')"
blocked 'T-218: docs' 'fix: 재고' "$(body 'T-218' '')"
blocked 'T-218-9: docs' 'fix: 재고' "$(body 'T-218-9' '')"
blocked 'T-01-1: docs' 'fix: 재고' "$(body 'T-01-1' '')"
blocked 'T-218-3: 이 번호를' 'feat: 재고' "$(body 'T-218-3' '')"
blocked 'T-05: 이 번호를' 'feat: 재고' "$(body 'T-05' '')"
blocked 'T-218-2: 손으로' 'feat: 손동작' "$(body 'T-218-2' '')"
blocked 'T-218-2: 손으로' 'feat: 손동작' "$(body 'T-218-2' '- T-218-2:')"
blocked 'T-218-2: 손으로' 'feat: 손동작' "$(body 'T-218-2' 'T-218-2 안 돌림')"
blocked 'T-218-2: 손으로' 'feat: 손동작' "$(body 'T-218-2' 'T-218-20: 손을 들자 넘어감')"
blocked 'T-03: 손으로' 'feat: 손동작' "$(body 'T-03' 'T-03-1: 손을 들자 넘어감')"
# 손으로 확인하는 시나리오는 번호마다 결과가 있어야 한다
passed 'feat: 손동작' "$(body 'T-03' '- T-03: 핑구가 손을 들었더니 다음 상품으로 넘어감')"
passed 'feat: 손동작' "$(body 'T-03, T-04' '- **T-03** 손을 들자 넘어감
- **T-04** 소리 끊김 없음')"
passed 'feat: 손동작' "$(body 'T-03, T-04' 'T-03
- 국환이 휴대폰에서 손뼉과 소리가 맞는 것을 봄
T-04
- 두 방송 소리가 안 섞임')"
passed 'feat: 손동작' "$(body 'T-03, T-04' 'T-03, T-04: 한 번에 이어서 눌러 보니 둘 다 됨' | windows)"
blocked '시나리오 번호' 'feat: 재고' ''
blocked '시나리오 번호' 'feat: 재고' "$(body '<!-- 번호(T-01) -->' '')"
blocked '시나리오 번호' 'feat: 재고' "$(body '<!-- 번호
T-01 -->' '')"
blocked '시나리오 번호' 'feat: 재고' "$(body '안 돌림' 'T-01')"
blocked 'T-99: docs' 'fix: 재고' "$(body 'T-99' '')"
blocked 'T-90: docs' 'fix: 재고' "$(body 'T-90' '')"
blocked 'T-02: 이 번호를' 'feat: 재고' "$(body 'T-01, T-02' '')"
blocked 'T-03: 손으로' 'feat: 손동작' "$(body 'T-03' '')"
blocked 'T-04: 손으로' 'feat: 손동작' "$(body 'T-03, T-04' '- T-03: 손을 들자 넘어감')"
blocked 'T-04: 손으로' 'feat: 손동작' "$(body 'T-03, T-04' '- T-03: 손을 들자 넘어감
- T-04:' | windows)"
blocked 'T-03: 손으로' 'feat: 손동작' "$(body 'T-03, T-04' '- T-03:
- T-04: 두 방송 소리가 안 섞임')"
blocked 'T-03: 손으로' 'feat: 손동작' "$(body 'T-03' '손을 들자 넘어감')"
blocked 'T-03: 손으로' 'feat: 손동작' "$(body 'T-03' 'T-030: 손을 들자 넘어감')"
for none in 'T-03' 'T-03 안 돌림' '- T-03: 안 돌림 (기기 없음)' '- **T-03 손동작 · 수동** 안 돌림' \
  '- **T-03 손동작 · 수동** 안 돌림, 기기가 없어서' 'T-03: 아이폰에서 되감기 안 돌림 (기기 없음)' 'T-03: 안 돌림, 기기가 없어서' 'T-03 해당 없음' 'T-03
- 안 돌림'; do
  blocked 'T-03: 손으로' 'feat: 손동작' "$(body 'T-03' "$none")"
done
passed 'feat: 손동작' "$(body 'T-03' '- T-03: 아이폰에서 손을 들자 넘어감
- 안드로이드는 안 돌림 (기기 없음)')"

for f in backend/src/main/order/OrderService.java backend/src/main/resources/V1.sql infra/postgres/init.sql \
  .github/workflows/deploy.yml frontend/src/LoginPage.tsx ai-engine/app/payment.py \
  backend/src/main/PurchaseService.java backend/src/main/Inventory.java frontend/src/RefundPage.tsx; do
  change "$f"
  blocked '바뀌었습니다' 'fix: 수정' "$(body 'T-01' '')"
  blocked '바뀌었습니다' 'fix: 수정' "$(body 'T-01' '' | windows)"
  blocked '바뀌었습니다' 'fix: 수정' "$(body 'T-01' '- 해당 없음')"
  blocked '바뀌었습니다' 'fix: 수정' "$(body 'T-01' 'T-01 안 돌림')"
  blocked '바뀌었습니다' 'fix: 수정' "$(body 'T-01' '안 돌림, 시간이 없어서')"
  blocked '바뀌었습니다' 'fix: 수정' "$(printf '## 직접 돌려 본 것\n\n🤖 Generated with [Claude Code](https://claude.com/claude-code)\n\nhttps://claude.ai/code/x\n')"
  passed 'fix: 수정' "$(body 'T-01' '- 우진: 두 창에서 구매를 눌렀더니 한쪽만 주문됨')"
  passed 'fix: 수정' "$(body 'T-01' '- AI(브라우저 두 창): 구매를 눌렀더니 한쪽만 주문됨')"
done
# 운영 배포 설정은 머지 전에 돌린 명령과 결과를 받는다.
for f in backend/Dockerfile frontend/Dockerfile ai-engine/Dockerfile \
  infra/docker-compose.app.yml infra/docker-compose.ai.yml infra/nginx/default.conf \
  infra/systemd/tcomuse-boot-deploy@.service infra/scripts/ssm-deploy.sh \
  infra/scripts/boot-deploy.sh infra/scripts/deploy-targets.sh infra/scripts/publish-deploy-manifest.sh; do
  change "$f"
  blocked '바뀌었습니다' 'fix: 설정' "$(body '' '')"
  blocked '바뀌었습니다' 'fix: 설정' "$(body '' '해당 없음 (머지 후 배포)')"
  blocked '바뀌었습니다' 'fix: 설정' "$(body '' '안 돌림 (환경 미구성)')"
done
change infra/scripts/ssm-deploy.sh
passed 'fix: 설정' "$(body '' '담당자가 bash -n infra/scripts/ssm-deploy.sh 실행, 종료 코드 0')"

for f in infra/AGENTS.md infra/docker-compose.yml infra/local/sample.conf \
  backend/src/test/LoginTest.java ai-engine/tests/test_payment.py; do
  change "$f"
  passed 'test: 시험' "$(body 'T-01' '')"
done

# 본문은 글자일 뿐 실행되지 않아야 한다
change docs/api.md
passed 'fix: $(touch hacked)' "$(body '$(touch hacked) `touch hacked`' '"; touch hacked; "')"
[ ! -e hacked ] || { echo '본문이 실행됐습니다' >&2; exit 1; }
echo 'PR 검사 시험 통과'
