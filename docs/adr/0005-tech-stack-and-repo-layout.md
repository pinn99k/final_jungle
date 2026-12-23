# 0005. 기술 스택·모노레포 구조·앱 책임 경계를 고정한다

상태: 제안
날짜: 2026-12-22
결정한 사람: 강민구
관련: 이슈 #52 (T11), [decisions.md](../product/decisions.md) T11·T12·T18·T19, [ADR-0001](0001-ai-collaboration-and-repo-conventions.md)

## 한 줄 요약
한 저장소(모노레포)에 `frontend/`(React·TS·Vite) · `backend/`(Java 21 · Spring Boot 3.5.x · Gradle Kotlin DSL · 단일 앱) · `ai-engine/`(Python, STT + 1·2·3단계 판정) · `infra/`를 독립 컨테이너로 두고, 저장소는 PostgreSQL + Redis로 고정하며 `ai-engine`은 PostgreSQL에 직접 접속하지 않는다.

## 맥락
12/30 MVP 1차 발표까지 8일이 남았다. 저장소 구조, 핵심 스택, 그리고 `backend`와 `ai-engine` 사이의 책임 경계(특히 STT·1단계 규칙 엔진 위치와 DB 접근 권한)가 정해지지 않으면 5명이 스캐폴드·인증(`#53`)·연동 계약(`#59`)·배포(`#60`)에 동시에 착수할 수 없다.

### 제약
- 개발 일정: 12/30 MVP 1차, 1/6 체험 세션, 1/13 폴리싱, 1/23 최종 발표 (약 4.5주).
- 팀 5명: 백엔드 경험은 Java/Spring 중심, AI PoC는 Python 기반.
- 모의 결제와 테스트 계정으로 5주간 시연하는 공개 저장소 프로젝트(실제 송금·실명 개인정보 없음).
- EC2 물리 배치는 `#60 (T19)`, 프론트 세부 라이브러리는 `#66`, AI 내부 Python 툴링은 AI 담당자(도영) 영역으로 위임한다.

## 판단 기준
1. 8일 안에 5명이 설정 충돌 없이 병렬 개발을 시작할 수 있는가
2. 라이브러리·AI 코딩 도구 호환성이 검증되어 디버깅 낭비가 적은가
3. AI 장애가 방송·주문으로 번지지 않도록 프로세스·데이터 경계가 격리되는가
4. 앱 간 계약(`docs/api/`)과 코드 변경을 한곳에서 동기화할 수 있는가

## 선택지

### 1. 저장소 구조
- **A. 모노레포 1개 (`frontend/`, `backend/`, `ai-engine/`, `infra/`, `docs/`) (선택)**
  - 장점: 계약 문서(`docs/api/`), ADR, 코드를 한 저장소·같은 PR에서 동기화할 수 있고, `ADR-0001`의 훅·규칙을 한 번만 적용한다. GitHub Actions `paths` 필터로 바뀐 앱만 독립 빌드·배포할 수 있다.
  - 단점: 폴더별 소유권 규칙을 `AGENTS.md`에 명시해 서로 영역을 건드리지 않게 관리해야 한다.
- **B. 앱별 멀티레포 3개**
  - 탈락 이유: 5명·4주 일정에서 계약 변경마다 PR 3개와 버전 정합성·훅을 3중으로 관리하는 비용이 더 크다.

### 2. 백엔드 프레임워크·버전 (Java 21 · Gradle)
- **A. Spring Boot 3.5.x + Java 21 (선택)**
  - 장점: JPA, Flyway, Spring Data Redis, STOMP, Redisson, Testcontainers 등 핵심 라이브러리가 충돌 없이 검증되어 있고, 팀원·AI 코딩 도구의 생성 코드 1회 통과율이 높다. Java 21은 17의 상위 호환이면서 가상 스레드(Virtual Threads)까지 지원한다.
  - 단점: 3.5.x의 무료 오픈소스(OSS) 보안 패치 지원이 2026-06-30에 종료됐다.
- **B. Spring Boot 4.1.x + Java 21**
  - 장점: 현재 OSS 보안 패치를 받는 최신 안정 라인.
  - 탈락 이유: Jackson 2→3 패키지 전환(`tools.jackson`), 자동 설정 모듈 분리, `@MockBean` 제거 등 하위 호환 깨짐이 커서 8일 MVP 일정 내 서드파티 호환·AI 코드 수정 마찰 위험이 크다.

### 3. 백엔드 구조 및 DB 접근 경계
- **A. 단일 Spring 앱(도메인 패키지 분리) + `ai-engine` PostgreSQL 비접속 (선택)**
  - 어떻게 동작하나: 커머스·라이브·외주 마켓·관리 엔진은 Spring 앱 1개 안에서 도메인 패키지로 분리하고, 런타임·장애 성격이 다른 `ai-engine`만 독립 컨테이너로 분리한다. `ai-engine`은 PostgreSQL에 직접 붙지 않고 `backend`가 Redis에 올린 방송 상품 컨텍스트 스냅샷(또는 내부 읽기 API)만 참조한다.
  - 장점: 4주 일정에 과도한 MSA 분산 트랜잭션 비용을 피하면서도, 스키마 결합과 DB 커넥션 풀 경합을 막고 AI 장애를 격리한다.
- **B. 백엔드 MSA 분리 또는 `ai-engine`의 PostgreSQL 직접 `SELECT`**
  - 탈락 이유: MSA 분리는 5인·4주 일정에 과투자이며, 공유 DB 직접 조회는 `backend` 스키마 변경 시 `ai-engine` 런타임 장애와 DB 커넥션 풀 경합을 일으킨다.

### 4. DB 및 실시간·큐 저장소
- **A. PostgreSQL + Redis (선택)**
  - 장점: PostgreSQL은 `pg_trgm` GIN 인덱스로 50만 화장품 한글 부분 검색(`LIKE '%…%'`)을 별도 검색 서버 없이 풀고, `JSONB`로 화장품 성분·기능성 인증·감사 로그 근거를 유연하게 저장한다. Redis는 한정 딜 앞단 거르기(부하 시험에서 필요할 때, [ADR-0013](0013-limited-deal-concurrency.md))·상품 스냅샷 캐시(`TTL`)·채팅 Pub/Sub·AI 연동 Streams(`MAXLEN ~ 10000`) 4가지를 컨테이너 1대로 해결한다.
- **B. MySQL 8 + Apache Kafka**
  - 탈락 이유: MySQL에서 50만 한글 부분 검색을 풀려면 별도 검색 엔진이나 `ngram` 튜닝 부담이 커지고, 동시 방송 10~30채널 규모에서 Kafka 브로커 운영·메모리 추가는 과투자다.

## 결정

| 영역 | 확정 값 | 책임 경계 · 위임 |
|---|---|---|
| `frontend/` | **React + TypeScript + Vite** (SPA) | 프론트 뼈대(민구), 세부 라이브러리·토큰·3셸은 `#66` |
| `backend/` | **Java 21 · Spring Boot 3.5.x · Gradle(Kotlin DSL) · Spring Data JPA** *(성능 쿼리는 `@Query`/SQL 혼합)* | 커머스 · 라이브 · 경량 외주 마켓 · 관리 엔진(판정 결과 수신·경고/주의·정정 전파·감사 로그). 내부 패키지 세부는 백엔드 스캐폴드 시 합의 |
| `ai-engine/` | **Python** | **STT 수신·발화 청킹 + 1·2·3단계 판정 파이프라인(1단계 규칙 엔진 포함)**. 세부 프레임워크·도구는 도영 확정 |
| `infra/` | 앱별 독립 Docker 컨테이너 + 로컬 `docker-compose.yml` | 로컬 PG(`pg_trgm`)·Redis 통일. EC2 물리 배치·CI/CD는 우진 `#60` |
| 데이터 · 통신 | **PostgreSQL + Redis** | `ai-engine` PostgreSQL 직접 접속 금지. 앱 간 이벤트·STOMP 계약은 `#59 (T18)` |

```text
final_jungle/
├── frontend/      # React + TS + Vite (SPA)
├── backend/       # Spring Boot 3.5.x · Java 21 (단일 앱, 도메인 패키지 분리)
├── ai-engine/     # Python (STT + 1·2·3단계 판정)
├── infra/         # docker-compose.yml, 배포 스크립트
└── docs/          # 정본 문서 (product, architecture, api, adr, conventions)
```

## 트레이드오프
- **Spring Boot 3.5.x OSS 보안 패치 종료:** 5주 모의 결제·테스트 계정 시연 범위에서 8일 MVP 속도와 호환성을 우선했다. Actuator 외부 비노출, HTTPS, 권한 검증, 발표 종료 후 서버 내림으로 리스크를 통제한다. 상용 장기 운영 전환 시 4.1.x 업그레이드가 필요하다.
- **PostgreSQL MVCC·커넥션 비용:** 한 행에 집중되는 `UPDATE`(한정 딜 재고)는 PostgreSQL 조건부 `UPDATE`로 시작하고, 재고보다 많은 요청이 DB를 막는 것이 부하 시험에서 확인되면 Redis 원자 차감을 앞단에 붙인다([ADR-0013](0013-limited-deal-concurrency.md)). HikariCP 커넥션 풀 상한을 제한한다.
- **Redis 다역할 집중(메모리·SPOF):** Streams에 `MAXLEN ~ 10000`, 캐시에 `TTL`을 강제하고, 주문·상품 원본은 PostgreSQL에 둔다. AI Streams 발행 예외는 삼켜 방송·주문을 격리한다.
- **모노레포 빌드 중복 & 단일 백엔드 빌드 파급:** GitHub Actions `paths` 필터(`#60`)와 PR별 빌드 체크로 완화한다.

## 검증
- `12/24`까지 `infra/docker-compose.yml`로 PostgreSQL(`pg_trgm` 포함)·Redis가 팀원 전원 로컬에서 동일하게 기동되고, 3개 앱 Hello World가 독립 컨테이너로 실행되는지 확인한다.
- `ai-engine` 설정에 PostgreSQL 접속 정보가 없음을 코드·환경변수에서 확인한다.

## 다시 볼 조건
- 상용 장기 운영으로 전환하거나 치명적 Spring 3.5 보안 이슈가 시연에 직접 영향을 주면 Spring Boot 4.1.x 마이그레이션을 검토한다.
- Redis 메모리·부하 경합이 부하 테스트(`#62 T21`)에서 병목으로 측정되면 캐시 Redis와 Streams Redis를 컨테이너로 분리한다.

## 참고
- 이슈 `#52` (`T11`), `#59` (`T18`), `#60` (`T19`), `#66` (프론트 스펙)
- [TCOMUSE 기획안](../product/plan.md), [미결정 사항 및 기술 결정 분배표](../product/decisions.md)
- [ADR-0001](0001-ai-collaboration-and-repo-conventions.md)
