# TCOMUSE

라이브커머스 서비스입니다. 무엇을 만드는지는 [요구사항 명세서](docs/requirements.md)에 있습니다.

> 2026년 12월 24일에 기획을 바꾸고 처음부터 다시 만들고 있습니다. 지금은 로그인, 방송, 채팅, 주문, 리포트를 얇게 이은 서버가 있고 화면을 붙이는 중입니다. 예전 코드와 문서는 [여기](https://github.com/pinn99k/final_jungle/tree/f9df895f4f13c752523e53b6b5bc769eac3432a1)에 그대로 있습니다.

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

이 구성은 새 기획에서 다시 정하기 전까지 쓰는 기본값입니다. 바꾸는 방법과 이유는 [ADR](docs/adr.md)에 적습니다.

## 2. 실행 방법

레포를 받은 뒤 한 번만 실행합니다. 커밋 제목, 브랜치 이름, 문서 목록을 git이 검사합니다.

```sh
sh scripts/setup.sh
cp .env.example .env
```

`.env`의 `TEST_ACCOUNT_PASSWORD`와 `TEST_ADMIN_PASSWORD`에 아무 비밀번호나 정해 적습니다. 그러면 백엔드를 켤 때 테스트 계정, 상품 세 개, 켤 수 있는 방송 세 개가 저절로 들어갑니다. 비워 두면 들어가지 않습니다.

| 역할 | 테스트 계정 | 비밀번호 |
|---|---|---|
| 쇼호스트 | `showhost@tcomuse.test` | `TEST_ACCOUNT_PASSWORD` |
| 소비자 | `buyer@tcomuse.test` | `TEST_ACCOUNT_PASSWORD` |
| 기업 | `company@tcomuse.test` | `TEST_ACCOUNT_PASSWORD` |
| 운영자 | `admin@tcomuse.test` | `TEST_ADMIN_PASSWORD` |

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
docker compose --env-file .env -f infra/docker-compose.yml up -d
```

앱을 켜고 검사하는 명령은 [frontend](frontend/AGENTS.md), [backend](backend/AGENTS.md), [ai-engine](ai-engine/AGENTS.md)의 AGENTS.md에 있습니다.

## 3. 문서

문서는 8종만 둡니다.

| 알고 싶은 것 | 문서 |
|---|---|
| 무엇을 어디까지 만드나 | [요구사항 명세서](docs/requirements.md) |
| 서버와 데이터 흐름 | [아키텍처 구성도](docs/architecture.md) |
| DB 표와 관계 | [ERD](docs/erd.md) |
| 앱끼리 주고받는 형식 | [API 명세서](docs/api.md) |
| 왜 이렇게 정했나 | [ADR](docs/adr.md) |
| 되어야 하는 장면과 예외 | [테스트 시나리오](docs/test-scenarios.md) |
| 일하는 순서와 규칙 (AI와 사람) | [AGENTS.md](AGENTS.md) |

할 일과 진행 상황은 [이슈 #127](https://github.com/pinn99k/final_jungle/issues/127)과 [프로젝트 보드](https://github.com/users/pinn99k/projects/13)에 있습니다.

## 4. 팀

Krafton Jungle 13기 나만무 1조: 강민구, 국환, 김민기, 김우진, 이도영
