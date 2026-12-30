# SALGU

라이브커머스 서비스입니다. 무엇을 만드는지는 [요구사항 명세서](docs/requirements.md)에 있습니다.

> 2026년 12월 24일에 기획을 바꾸고 처음부터 다시 만들고 있습니다. 지금은 모두가 함께 쓰는 바탕만 있고, 기능은 플로우를 나눠 만들고 있습니다. 예전 코드와 문서는 [여기](https://github.com/pinn99k/final_jungle/tree/f9df895f4f13c752523e53b6b5bc769eac3432a1)에 그대로 있습니다.

## 목차

1. 기술 스택
2. 실행 방법
3. 문서
4. 팀

## 1. 기술 스택

| 폴더 | 맡는 일 | 기술 |
|---|---|---|
| `frontend/` | 화면 | React 19, TypeScript, Vite, Tailwind |
| `backend/` | 업무 규칙과 데이터 | Java 21, Spring Boot 3.5, PostgreSQL 16 |
| `ai-engine/` | AI 처리 | Python 3.12, FastAPI |
| `infra/` | 서버와 배포 | Docker, AWS, GitHub Actions |

바꾸는 방법과 이유는 [ADR](docs/adr.md)에 적습니다.

## 2. 실행 방법

레포를 받은 뒤 한 번만 실행합니다. 커밋 제목, 브랜치 이름, 문서 목록을 git이 검사합니다.

```sh
sh scripts/setup.sh
cp .env.example .env
```

Docker만 있으면 앱 세 개를 모두 켤 수 있습니다.

```sh
docker compose --env-file .env -f infra/docker-compose.yml --profile apps up --build -d
```

| 켜졌는지 확인 | 주소 |
|---|---|
| 화면 | http://localhost:3000 |
| 백엔드 | http://localhost:8080/api/health |
| AI 엔진 | http://localhost:8000/stt-health |

개발할 때는 DB와 Redis만 Docker로 켜고, 앱은 고치는 폴더에서 켭니다.

```sh
docker compose -f infra/docker-compose.yml up -d
```

화면을 열면 첫 화면에서 시연 방송으로 들어갈 수 있습니다. 로그인하려면 `.env`의 `TEST_ACCOUNT_PASSWORD`와 `TEST_ADMIN_PASSWORD`에 서로 다른 비밀번호를 정하고 백엔드를 켭니다. 계정은 [API 명세서](docs/api.md) 3장에 있습니다.

주문까지 해 보려면 `.env`에 토스페이먼츠의 테스트 키(`TOSS_CLIENT_KEY`, `TOSS_SECRET_KEY`)도 적습니다. 없으면 나머지는 그대로 되고 주문만 막힙니다. 받는 곳은 `.env.example`에 있습니다.

내 컴퓨터에서 켠 앱은 크롬에서 `http://localhost`나 `http://127.0.0.1`로 열어야 로그인됩니다. 로그인 쿠키는 HTTPS에서만 저장되고 이 두 주소만 예외입니다. 휴대폰에서 `http://192.168.0.5:5173`처럼 내 컴퓨터의 IP로 열면 로그인, 실시간 소식, 카메라가 되지 않습니다. 휴대폰은 배포된 HTTPS 주소로 확인합니다.

`npm run dev`로 켠 화면(http://localhost:5173)에서 점선으로 된 칸은 아직 만들지 않은 자리이고, 어느 플로우가 만들지 적혀 있습니다. Docker로 켠 화면(3000)과 배포한 화면에는 보이지 않습니다.

백엔드를 켜면 빈 DB에 시연 자료가 들어갑니다. 회원 네 명(수아, 지민, 포근상점, 운영자)과 상품 세 개, 시작 전, 방송 중, 끝난 방송이 하나씩입니다. 처음 상태로 되돌리거나 예전 기획의 DB가 남아 백엔드가 켜지지 않으면 비우고 다시 켭니다. 내 컴퓨터의 DB가 모두 지워집니다.

```sh
docker compose -f infra/docker-compose.yml down -v
```

상품을 더 채워 보려면 `scripts/seed/`의 더미 상품 1,000개와 더미 기업 2,000곳을 넣습니다. 108개는 사진이 레포에 있어 바로 넣을 수 있고, 892개는 사진을 먼저 받습니다. 넣고 지우는 법, 새로 만들 때 지킬 것은 [더미 상품 만들기](.agents/skills/dummy-products/SKILL.md)에 있습니다. 배포 서버에는 허락 없이 넣지 않습니다.

앱을 켜고 검사하는 명령은 [frontend](frontend/AGENTS.md), [backend](backend/AGENTS.md), [ai-engine](ai-engine/AGENTS.md)의 AGENTS.md에 있습니다.

## 3. 문서

문서는 9종만 둡니다.

| 알고 싶은 것 | 문서 |
|---|---|
| 무엇을 어디까지 만드나 | [요구사항 명세서](docs/requirements.md) |
| 화면의 색, 여백, 배치, 버튼 | [디자인 가이드](docs/design.md) |
| 서버와 데이터 흐름 | [아키텍처 구성도](docs/architecture.md) |
| DB 표와 관계 | [ERD](docs/erd.md) |
| 앱끼리 주고받는 형식 | [API 명세서](docs/api.md) |
| 왜 이렇게 정했나 | [ADR](docs/adr.md) |
| 되어야 하는 장면과 예외 | [테스트 시나리오](docs/test-scenarios.md) |
| 일하는 순서와 규칙 (AI와 사람) | [AGENTS.md](AGENTS.md) |

할 일과 진행 상황은 [이슈 #127](https://github.com/pinn99k/final_jungle/issues/127)과 [프로젝트 보드](https://github.com/users/pinn99k/projects/13)에 있습니다.

## 4. 팀

Krafton Jungle 13기 나만무 1조: 강민구, 국환, 김민기, 김우진, 이도영
