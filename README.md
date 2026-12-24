# TCOMUSE

말을 믿고 살 수 있는 라이브커머스. 쇼호스트의 과장·허위 광고 발언을 AI가 방송 중에 실시간으로 잡아냅니다.

[📋 프로젝트 보드](https://github.com/users/pinn99k/projects/13) · [기획안 정본](docs/product/plan.md) · [진행 가이드](가이드/)

## 목차

1. 무엇을 만드나
2. 핵심 기능
3. 구조 한눈에 보기
4. 시작하기
5. 문서 지도
6. 팀
7. 기여 방법

## 1. 무엇을 만드나

라이브 방송은 사전 검수가 어렵습니다. 화장품법상 부당 광고의 1차 행정·실증 책임은 판매 주체인 기업에 돌아가지만, 외주 쇼호스트의 실시간 발언을 방송 중에 막을 수단이 없습니다. TCOMUSE는 발화를 실시간으로 판정해 쇼호스트에게 경고하고, 구매자에게는 정정 안내·미구매자에게는 주의 안내를 띄웁니다.

상품 종류는 제한하지 않고, 발언 판정은 화장품으로 먼저 검증합니다. (법적 처분을 대신하지 않고, 방송 중 예방과 플랫폼 내부 제재만 운영자 승인으로 집행합니다.)

## 2. 핵심 기능

- **실시간 판정 엔진:** 규칙, 경량 분류기, LLM + RAG 세 단계로 발화를 판정합니다. 목표는 발화부터 화면 경고까지 p95 5초이며, AI 장애 시 규칙 단독 모드로 자동 강등됩니다.
- **라이브 구매 · 대량 검색:** 한정 딜을 초과판매 없이 처리하고, 구매 완료 시 같은 화면에서 구매자 상태(정정 안내·주문 상세 이력)로 전환됩니다. 50만 상품 조회·검색을 지원합니다.
- **경량 외주 마켓:** 4역할(구매자·기업·쇼호스트·운영자) 구조로 기업이 방송을 의뢰하고, 쇼호스트가 지원하고, 기업이 선정합니다.
- **운영 관제 · 감사 로그:** 자동 조치는 감사 로그로 되돌릴 수 있으며, 금전·제재는 운영자 승인을 거칩니다.

## 3. 구조 한눈에 보기

전체 그림은 [docs/architecture/](docs/architecture/)에 있습니다.

## 4. 시작하기

저장소를 받은 뒤 한 번 실행합니다. 커밋·브랜치 규칙 자동 검사가 켜집니다.

```sh
sh scripts/setup.sh
```

### 로컬 DB · Redis 기동 (`infra/docker-compose.yml`)

```sh
cp .env.example .env
docker compose -f infra/docker-compose.yml up -d
```

- PostgreSQL 16 (`pg_trgm` 확장 자동 설치): `localhost:5432`
- Redis 7 (`notify-keyspace-events Egx` 활성화): `localhost:6379`
- 3개 앱 Hello World까지 컨테이너로 함께 띄우려면:
  ```sh
  docker compose -f infra/docker-compose.yml --profile apps up --build -d
  ```

### 백엔드 실행 · 테스트 계정

PostgreSQL과 Redis를 먼저 띄우고, 테스트 계정의 비밀번호를 직접 정해 실행합니다. 비워 두면 그 계정을 만들지 않습니다.

```sh
cd backend
TEST_ACCOUNT_PASSWORD=<직접 정한 값> TEST_ADMIN_PASSWORD=<다른 값> ./gradlew bootRun
```

- 계정: `buyer`, `company`, `showhost`, `admin` 뒤에 `@tcomuse.test`. `admin`만 `TEST_ADMIN_PASSWORD`를 씁니다.
- `./gradlew check`는 테스트용 PostgreSQL과 Redis를 Docker로 띄웁니다. Docker가 꺼져 있으면 로그인·DB 테스트를 건너뜁니다.
- 로그인 요청 방법: [docs/api/auth.md](docs/api/auth.md)

### 앱별 로컬 검사 · 포맷 정리

| 폴더 | 자동 포맷 정리 | 검사 (CI 동일) |
|---|---|---|
| `backend/` | `./gradlew spotlessApply` | `./gradlew check` |
| `frontend/` | `npx prettier --write .` | `npx prettier --check . && npm run lint && npm run build` |
| `ai-engine/` | `ruff format . && ruff check --fix .` | `pip install -r requirements.txt`(처음 한 번) 뒤 `ruff format --check . && ruff check . && python -m unittest discover -s tests` |

## 5. 문서 지도

| 알고 싶은 것 | 문서 |
|---|---|
| 프로젝트 보드 | [GitHub Projects #13](https://github.com/users/pinn99k/projects/13) |
| 기획과 범위 | [docs/product/](docs/product/) |
| 구조와 흐름 | [docs/architecture/](docs/architecture/) |
| 왜 이렇게 정했나 (ADR) | [docs/adr/](docs/adr/) |
| API · 이벤트 계약 | [docs/api/](docs/api/) |
| AWS 인프라 · 배포 가이드 | [infra/README.md](infra/README.md) |
| 브랜치·커밋·PR 규칙 | [docs/conventions/](docs/conventions/) |
| 와이어프레임·디자인 체크리스트 | [docs/디자인/](docs/디자인/) |
| 정글 진행 가이드 | [가이드/](가이드/) |

AI 에이전트를 쓴다면 [AGENTS.md](AGENTS.md)를 먼저 읽게 하세요.

## 6. 팀

Krafton Jungle 13기 나만무 1조: 강민구, 국환, 김민기, 김우진, 이도영

## 7. 기여 방법

모든 변경은 PR로 올리고 작성자 제외 1명 이상 승인을 받습니다. 문서도 마찬가지입니다. 되돌리기 비싼 결정은 코드보다 ADR을 먼저 씁니다.
