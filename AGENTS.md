# AGENTS.md

레포 공통 AI 규칙의 원본(SSOT). 사람도 같은 규칙을 따른다.
다른 파일명이 필요한 도구(CLAUDE.md 등)는 이 파일을 참조하는 한 줄만 둔다.
상태: 초안 (팀 합의 전)

## 0. 이 파일 관리
- 수정 제안은 누구나 PR. 관리 담당 1명이 중복·충돌·분량을 정리한다. 담당: (미정)
- 작은 수정(명령어·경로, 반복 실수 팁): 1명 승인 후 머지, 소통 채널에 1줄 공유.
- 큰 수정(폴더 구조, 아키텍처, API 형식, 컨벤션): 팀 합의 후 머지.
- 추가 기준: AI가 같은 실수를 2번 이상 했을 때만. 린터·포매터로 막을 수 있는 규칙은 넣지 않는다.
- 주간 회고 때 낡은 내용 정리. 100~150줄 유지.
- AI 도구·IDE는 각자 자유. 런타임·패키지 매니저·lockfile·린터/포매터 설정·이 파일은 통일. 개인 IDE·AI 로컬 설정은 `.gitignore`.
- **보안(Public 레포):** 시크릿·API 키·`.env` 파일은 절대 커밋하지 않는다 (키 목록 예시는 `.env.example`만).

## Project
- **TCOMUSE** — 신뢰 기반 라이브커머스. 핵심 = AI 실시간 광고 판정 엔진.
- 상품 종류는 제한하지 않는다. 발언 판정은 화장품으로 먼저 검증하고 한 종류를 더한다. 위반 유형 6종 분리 제안(검증 중; [기획안](docs/product/plan.md) §3.2 참조).
- 판정 3단계: 규칙 → 경량 분류기 → LLM + RAG. 목표 지연 p95 5초.
- 결제는 모의 결제와 토스 **테스트** 결제만. 실제 결제용 키(`live_`)와 송금은 금지.
- 만들 기능: [최종](docs/product/feature-spec.md) · [MVP](docs/product/mvp-spec.md). 목록에 없는 기능은 만들지 않는다.

### 앱 폴더 경계 (초안 · ADR-0005)
| 폴더 | 역할 · 스택 | 소유 경계 |
|---|---|---|
| `frontend/` | React · TypeScript · Vite (SPA) | 뼈대(민구) · 기능별 화면(담당자) |
| `backend/` | Java 21 · Spring Boot 3.5.x · Gradle(Kotlin DSL) · 단일 앱 | 커머스 · 라이브 · 외주 마켓 · 관리 엔진 (PG 쓰기 소유) |
| `ai-engine/` | Python (STT + 1·2·3단계 판정, 1단계 규칙 포함) | 도영 (PostgreSQL 직접 접속 금지) |
| `infra/` | Docker 컨테이너 · 로컬 `docker-compose.yml` · 배포 | 우진 |

## 1. 문서 위치
정본은 한 곳에만 쓰고, 다른 곳에서는 링크한다.

| 폴더 | 내용 |
|---|---|
| docs/product/ | 기획, 범위(반드시·가능하면·제외), 일정 |
| docs/architecture/ | 전체 그림, 흐름, 지연 예산 |
| docs/api/ | 앱 사이 계약 (엔드포인트, 이벤트 형식) |
| docs/adr/ | 되돌리기 비싼 결정 기록 |
| docs/conventions/ | 브랜치·커밋·PR·코딩 스탠다드 |
| docs/디자인/ | 와이어프레임·UI 디자인 체크리스트 |

- 작업 전 관련 문서를 먼저 읽는다.
- 문서와 코드가 다르면 멈추고 사람에게 묻는다. 임의로 한쪽에 맞추지 않는다.
- 범위의 "제외" 목록 기능은 만들지 않는다.

## 2. 문서 작성
- `docs/` 아래 문서는 제목 바로 아래에 `상태: 초안 | 확정`.
- 초안 문서의 내용은 확정된 사실로 취급하지 않는다.
- 문서 PR을 올리기 전 기존 `docs/` 정본(기획·흐름·ADR·API)과 수치·용어·범위 충돌이 없는지 AI로 먼저 교차 점검한다.
- AI가 읽는 문서: 짧은 목록. 이 파일은 100~150줄, 넘치면 `docs/`로 옮기고 링크.
- 사람이 읽는 문서: 목차 + 짧은 산문.
- 추측은 `[추측]`으로 표시한다.

## 3. ADR
- 되돌리기 비싼 결정(개발 환경·협업 규칙, 스키마, API·이벤트 형식, 앱 경계, 외부 의존성, 동시성 방식)은 코드 전에 ADR 초안.
- 새 ADR: `sh scripts/new-adr.sh <영문-요약> "<한글 제목>"`. 선택지 2개 이상, 탈락 이유, 트레이드오프 필수.
- 기준·이름 규칙: [docs/adr/README.md](docs/adr/README.md) / 템플릿: [docs/adr/0000-template.md](docs/adr/0000-template.md)

## 4. 브랜치·커밋
- GitHub Flow. `main` 직접 push 금지. 새 브랜치는 최신 `origin/main`에서 분기한다.
- 브랜치 `<type>/<영문-소문자-요약>`, 커밋·PR 제목 `<type>: <한글 요약>`.
- 처음 한 번 `sh scripts/setup.sh` → 커밋·브랜치 규칙을 git이 자동 검사.
- 상세: [docs/conventions/git.md](docs/conventions/git.md)

## 5. PR
- 이슈·기능 1개. 작성자 제외 1명 이상 승인 후 squash merge.
- 요청 범위 밖 파일 수정·리팩터링을 섞지 않는다. 테스트를 삭제·스킵해 통과시키지 않는다.
- 작성자가 모든 변경 코드(AI 생성 포함)를 설명할 수 없으면 머지하지 않는다.
- 코딩 스탠다드(포매터·핵심 규칙): [docs/conventions/code.md](docs/conventions/code.md)
- 주석은 한국어로, 코드만 봐서는 알 수 없는 이유와 제약만 적는다. ([code.md](docs/conventions/code.md) C4)
- 상세: [docs/conventions/pr.md](docs/conventions/pr.md) / 템플릿: [.github/pull_request_template.md](.github/pull_request_template.md)
- AI로 리뷰할 때는 [코드](docs/conventions/review-code.md)·[문서](docs/conventions/review-doc.md) 리뷰 템플릿을 채워 보고한다. 승인은 사람이 한다.

## 6. 코드와 문서를 같이 고친다
같은 PR 안에서 고친다.

| 이 변경이 있으면 | 이 문서를 고친다 |
|---|---|
| API·이벤트 형식 변경 | docs/api/ |
| ADR 대상 결정 | docs/adr/ 새 파일 |
| 흐름·구조 변경 | docs/architecture/ |
| 범위 변경 | docs/product/ |
| 실행 방법 변경 | README.md |
