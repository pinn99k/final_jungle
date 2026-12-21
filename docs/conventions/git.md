# 브랜치 · 커밋 규칙

상태: 초안

## 브랜치 (GitHub Flow)
- `main` + 기능 브랜치만. `develop` 없음.
- `main` 직접 push 금지 (GitHub Ruleset: PR + 작성자 제외 1명 이상 승인).
- 새 브랜치는 항상 최신 `origin/main`에서 분기하고, PR 전 `main` 최신 변경을 반영한다.
- 기능 브랜치는 1~2일 단위로 작게 쪼개 자주 통합.
- 이름: `<type>/<영문-소문자-요약>`, 이슈 연결 시 `<type>/<이슈번호>-<요약>`. 한글 금지.
  - 예) `feat/live-chat`, `feat/24-live-chat`, `fix/token-refresh`

## 커밋 · PR 제목
- 형식: `<type>: <한글 요약>`
- type 7개 고정

| type | 뜻 |
|---|---|
| feat | 기능 |
| fix | 버그 |
| refactor | 리팩터링 |
| docs | 문서 |
| style | 포맷 |
| test | 테스트 |
| chore | 설정 · 패키지 |

- squash merge라 `main`에 남는 것은 PR 제목이다. PR 제목은 반드시 이 형식.

## 자동 검사 (처음 한 번만 설정)
저장소를 받은 뒤 한 번 실행한다.
```sh
sh scripts/setup.sh
```
이후 규칙을 어기면 git이 막고 고치는 법을 알려 준다. 따로 외울 필요가 없다.
*(`.gitattributes`로 셸·훅 파일은 Windows/macOS 모두 LF 줄바꿈을 유지한다.)*

| 시점 | 검사 | 어기면 |
|---|---|---|
| 커밋할 때 | 제목이 `<type>: <요약>` 형식인지 | 커밋 막힘 |
| push할 때 | `main`에 직접 push하는지 | push 막힘 |
| push할 때 | 브랜치 이름이 규칙에 맞는지 (원격 삭제 제외) | push 막힘 |
| push할 때 | `main` 대비 변경이 500줄 넘는지 (lockfile 제외) | 경고만 |

커밋 창을 열면 형식과 type 목록이 미리 적혀 있다 (`.gitmessage`).

## GitHub 설정 (저장소 관리자가 한 번)
로컬 검사는 설정을 안 한 사람에게는 동작하지 않으므로, GitHub에서도 막는다.
- Settings → Rules → Rulesets (`main` 대상)
  - Require a pull request before merging, 작성자 제외 승인 1명 이상 (`require_last_push_approval`)
  - 관리자 포함 우회 불가 (`bypass_actors` 없음; 단 자동 달력 봇용 Deploy Key 우회는 예외 검토)
  - 브랜치 삭제 · 강제 푸시 차단
- Settings → General → Pull Requests (또는 Ruleset `allowed_merge_methods`)
  - Allow squash merging만 켜고 나머지 끄기
  - Default commit message: Pull request title

## 이슈
- 템플릿: [`.github/ISSUE_TEMPLATE/`](../../.github/ISSUE_TEMPLATE/) (`일정 · 할 일`, `기능 개발`, `버그 리포트`)
- 팀 달력에 반영할 이슈는 제목을 `[YYYY-MM-DD] [담당자] 할 일` 형식으로 작성한다 (`민구`, `민기`, `우진`, `도영`, `환`, `팀`).
- 완료 시 `Close`, 취소 시 `Not planned`로 닫는다.

