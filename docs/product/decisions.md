# TCOMUSE 미결정 사항 및 기술 결정 분배표

상태: 초안  
작성일: 2026-12-21 · 기준 문서: [TCOMUSE 기획안](plan.md)

## 진행 방법

1. 각자 맡은 파트의 항목을 조사·검증(필요 시 PoC)한 뒤 **결과** 칸에 결정안과 근거(수치·출처)를 채운다.
2. `ADR` 표시가 있는 항목은 결정이 나면 `sh scripts/new-adr.sh <영문-요약> "<한글 제목>"`으로 ADR 초안을 올려 팀 합의를 받는다.
3. 모든 기술 결정이 정리되면 [docs/architecture/](../architecture/README.md)와 [docs/api/](../api/README.md) 정본을 고정한다.

---

## 1. 기획 미결정 · 검증 대기 항목 (5건 + 참고 1건)

| ID | 항목 | 담당(안) | 선택지 / 확인할 것 | 마감 | ADR | 결과 |
|---|---|---|---|---|---|---|
| **P09** | 위반 유형 5종 검증 | 도영 · 민구 | 현행 5종 유지 vs `조건 누락` 6번 분리. 식약처 실물 데이터로 유형별 정답셋 문장 구성 가능한지 확인 | 12/23 | [0003](../adr/0003-violation-categories.md) | **제안:** 6종 분리 — DB 직접 대조(4번)와 고지 상태·기한 판단(6번)의 근거·조치를 분리. 식약처 적발 자료·거래 조건을 바탕으로 정답셋 검증 예정. 팀 승인·실측 대기 |
| **P11** | 기능성 화장품 구분 | 도영 · 민구 | 상품 DB `functionalCertifications` 필드로 "미백·주름" 구분 vs 시연 상품에서 기능성 제외 | 12/23 | [0004](../adr/0004-functional-cosmetics-handling.md) | **제안:** 일반·기능성 모두 포함; `functionalStatus`와 `functionalCertifications`, 심사·보고 근거를 저장하여 1·4번 판정 보조. 미확인은 검토 처리. 공식 자료 매핑·팀 승인 대기 |
| **P12** | 검증 제외 경계 | 민구 · 팀 | 최저가 비교·주관적 감상 제외 확정 여부 및 발표 경계표 문구 확인 | 12/23 | ADR (범위 묶음) | `TODO` |
| **P13** | 규정·상품 데이터 출처 | 민기 | 식약처 화장품 부당광고 공개 자료 실제 수집 형태·건수·필드 확인 (API 불가 시 가이드라인 JSON 시드 폴백) | 12/22 | | API 데이터가 없어, 가이드라인으로 JSON 시드로 폴백 |
| **P21** | 사건 생성·운영자 승인 수위 | 민구 · 팀 | 방송 수가 많을 때 운영자 개입을 어디까지 둘지: 임계치 초과 고위험 사건만 승인(Human-in-the-loop) vs 경고·자동화 비중 확대 | 12/23 | ADR | `TODO` (고민 중) |
| **P23** *(참고)* | 모바일 확장 범위 | 민구 | 시연용 **모바일 라이브 시청 1화면** 필수 확정. 홈 포함 2화면 또는 전체 반응형 앱 확장 여부 판단 | 12/26 | [0015](../adr/0015-mobile-scope.md) | `제안`: 12/30까지 라이브 시청 1화면만 완성, 홈은 그다음 |

---

## 2. 파트별 아키텍처 · 기술 결정 (T01 ~ T21)

### 2-1. 데이터 통신 · 미디어 (담당: 국환)

| ID | 결정 항목 | 선택지 / 확인할 것 | 전제 | ADR | 결과 |
|---|---|---|---|---|---|
| **T01** | **영상 송출 방식** | 처음부터 **AWS IVS (LL-HLS)** 채택 vs **MediaMTX** 3채널 먼저 검증(~12/26) 후 불가 시 IVS 전환 *(확정 결과가 ADR-0002 전제)* | P04, P19 | [0006](../adr/0006-streaming-architecture.md) | **제안:** AWS IVS Low-Latency + Web Broadcast/Player SDK. IVS 콘솔 재생·음성 확인(체감 3~4초), MediaMTX 로컬 3채널 PoC 비교. 브라우저 연동·지연 p95·실제 할당량/비용 검증 및 팀 승인 대기 |
| **T02** | **판정용 음성 분기 경로** | 브라우저(WebRTC/WS) 별도 음성 송출 vs OBS 이중 송출 vs 미디어 서버(FFmpeg/MediaMTX) 오디오 추출 | T01 | [0007](../adr/0007-audio-split-path.md) | **제안:** 브라우저 공유 음성 → AudioWorklet PCM/WSS → Python AI/STT 수신 모듈 → AWS 관리형 STT. 별도 STT EC2 없음; 동일 음성·타임스탬프·재접속 검증 및 팀 승인 대기 (서비스/청킹 T05) |
| **T03** | **지연 목표 & 구간별 지연 예산** *(도영 공동)* | 전체 `p95 5초` 목표 기준, 구간별 ms 예산 확정 (`음성전송 + 청킹 + STT + 1~3단계 판정 + 브로드캐스트`) | P19, T01 | ADR | `TODO` |
| **T04** | **정정 시점 동기화 구현 검증** | IVS Timed Metadata 또는 플레이어 스트림 시각 취득 가능 여부 확인. 불가 시 고정 지연 폴백으로 [ADR-0002](../adr/0002-correction-timing.md) 대체 | T01 | ADR-0002 검증 | `TODO` |

---

### 2-2. AI 판정 · RAG · 장애 격리 (담당: 도영)

| ID | 결정 항목 | 선택지 / 확인할 것 | 전제 | ADR | 결과 |
|---|---|---|---|---|---|
| **T05** | **STT 엔진 & 발화 청킹 전략** | 외부 STT API vs 자체 STT / 청킹 비교 PoC: `고정 3초+겹침` vs `Partial·Final 분리` vs `침묵(VAD) 분할` (인식률 ≥70%·지연 검증) | T03 | [0012](../adr/0012-stt-and-chunking-strategy.md) | **제안:** Amazon Transcribe + `Partial·Final 분리`(확정·문장 끝·3초 중 먼저). 방송 녹음 1건에서 글자 85.4%·중요 단어 79%로 70% 기준 통과. 문장의 14.2%가 자막에서 빠지는 문제가 남음. 다른 녹음 검증 및 팀 승인 대기 |
| **T06** | **3단계 판정 구조 & 라우팅 기준** | 1단계 규칙(`<50ms`) → 2단계 경량 분류기 → 3단계 LLM+RAG 간 에스컬레이션 임계치(의심도 점수 기준) 확정 | P09, P14 | ADR | `TODO` |
| **T07** | **1단계 규칙 엔진 & `ruleVersion` 관리** | 금칙어·정규식·형태소 매칭 방식, 스냅샷 교체 및 판정 로그 `ruleVersion` 저장 형식 | P07, P13 | | `TODO` |
| **T08** | **분류기 · LLM 모델 & 실행 위치** | 경량 분류기(로컬 CPU/GPU vs API), LLM 공급자·모델, 구조화 출력(JSON) 스키마, 호출 비용 상한 | T06 | ADR | `TODO` |
| **T09** | **상품 DB · 규정 RAG 구조 & 정답셋** | RDB 직접 조회 + 규정 벡터/키워드 검색 구조, 정답셋 규모 및 정확도 목표(재현율 ≥90% 등), P17 AI Q&A(`가능하면`) 재사용 여부 | P11, P13, P17 | ADR | `TODO` |
| **T10** | **AI 장애 감지 · 규칙 강등 정책** *(우진 공동)* | 단계별 타임아웃, 서킷 브레이커 연속 실패 임계치, 규칙 단독 모드 전환 및 자동 복구(Half-Open) 조건, UI 상태 표시 규약 | P16 | ADR | `TODO` |

---

### 2-3. 백엔드 · 트래픽 · 동시성 (담당: 민기)

| ID | 결정 항목 | 선택지 / 확인할 것 | 전제 | ADR | 결과 |
|---|---|---|---|---|---|
| **T12** | **인증·인가 방식 (REST + STOMP)** *(민구 공동)* | JWT(`Authorization: Bearer`) vs 세션 쿠키, WebSocket(`/ws`) 핸드셰이크 인증 방식, 4역할 RBAC 가드 확정 | P04, T11 | ADR | `TODO` |
| **T13** | **한정 딜 동시성 & 재고 복구 전략** | **차감**: PG 조건부 `UPDATE` vs Redisson 분산 락 vs Redis 원자 차감(Lua) *(단계적 적용 여부 포함)*<br>**복구**: 결제 실패·취소 시 즉시 롤백 vs TTL 예약 회수 + `Idempotency-Key` | P22 | [0013](../adr/0013-limited-deal-concurrency.md) | `제안` ([ADR-0013](../adr/0013-limited-deal-concurrency.md)): PG 조건부 `UPDATE`로 확정(1단계) → 재고보다 많은 요청이 DB를 막으면 Redis Lua 앞단 추가(2단계) · `Idempotency-Key` 유니크 제약 · 즉시 복구 + 만료 회수 병행. 팀 합의·부하 테스트 대기 |
| **T14** | **주문·결제 상태 머신 & TX 경계** | `PENDING_PAYMENT → PAID → CANCELLED` 상태 전이, 외부 I/O 분리 및 `AFTER_COMMIT` 이벤트 규약 확정 | P22, T13 | [0016](../adr/0016-order-state-and-transaction-boundary.md) | `제안` ([ADR-0016](../adr/0016-order-state-and-transaction-boundary.md)): 3상태 + `cancel_reason` · 주문·재고 커밋 → 트랜잭션 밖 모의 결제 → 결과 반영 · 조건부 상태 전이 · 알림은 `AFTER_COMMIT` + REST 재동기화. 팀 합의 대기 |
| **T15** | **50만 상품 조회·검색 설계** | 커서(No-Offset) 페이징 + `pg_trgm` 인덱스 구성, 시드 생성 및 개선 전후 `p95` 측정 기준 | P22 | | `TODO` |
| **T17** | **감사 로그 스키마 & 롤백 범위** *(우진 공동)* | 필수 기록 필드(판정 경로·`ruleVersion`·근거·실행자/승인자), 되돌리기(Revert) 지원 조치 범위(채팅 가림·정정·제재) | P15 | ADR | `TODO` |

---

### 2-4. 백엔드 · 인프라 · 중계 · 검증 (담당: 우진)

| ID | 결정 항목 | 선택지 / 확인할 것 | 전제 | ADR | 결과 |
|---|---|---|---|---|---|
| **T19** | **서버 배치 · 배포(CI/CD) 구조** | EC2 분리 구성(#1 웹/Spring · #2 AI/STT · #3 모니터링 vs 2대), DB·Redis 배치, 도메인·HTTPS(`wss://`), `paths` 기반 자동 배포 | T01, T11 | [0009](../adr/0009-infra-deployment-topology.md) | `제안` ([ADR-0009](../adr/0009-infra-deployment-topology.md)): CPU EC2 3대 역할 분리(단계 기동) · RDS(PG) · ElastiCache(Redis/Valkey) · 단일 도메인 ALB/ACM(`wss://`) · `paths` CI/CD |
| **T20** | **대규모 채팅·경고 중계 아키텍처** | 단일 Spring STOMP vs 다중 인스턴스 + Redis Pub/Sub(또는 Streams) 팬아웃, 동시 연결 목표치 통일(`5,000명` vs `1만 명`) | T19 | [0010](../adr/0010-realtime-chat-fanout.md) | `제안` ([ADR-0010](../adr/0010-realtime-chat-fanout.md)): 단계적 다중화(MVP 단일 STOMP → Spring 2대 + Redis Pub/Sub) · 가상 WebSocket 동시 연결 1만 명 |
| **T21** | **부하 테스트 & 핵심 증명 기준 통일** *(민기·도영 공동)* | 핵심 증명 수치 단일화(가상 구독·채팅 동시 접속·한정 딜·50만 상품·Mock 전사 다채널), k6 + Prometheus/Grafana 구성 | P22, T01, T20 | [0011](../adr/0011-load-test-and-observability.md) | `제안` ([ADR-0011](../adr/0011-load-test-and-observability.md)): k6 + Prometheus/Grafana(+ CloudWatch) · 핵심 증명 7대 지표 단일화(다채널 10채널 Mock · IVS 영상 부하 제외) |

---


### 2-5. 풀스택 · 공통 계약 (담당: 민구 + 팀 공통)

| ID | 결정 항목 | 선택지 / 확인할 것 | 전제 | ADR | 결과 |
|---|---|---|---|---|---|
| **T11** | **기술 스택 · 폴더 구조 · 앱 경계** | `frontend/`(React+TS+Vite), `backend/`(Spring Boot 3/Java 21), `ai-engine/`(Python), PostgreSQL, Redis 확정 및 `AGENTS.md` 폴더 소유권·린터 규칙 반영 | P04 | ADR | [ADR-0005](../adr/0005-tech-stack-and-repo-layout.md) 제안 · 프론트 라이브러리는 [ADR-0014](../adr/0014-frontend-libraries.md) 제안 |
| **T16** | **위반 점수식 · 사건 임계치** *(도영 공동)* | P09 확정 유형별 가중치(6종 분리 제안 검토), 사건 자동 생성 임계치, 집계 단위(방송당 vs 쇼호스트 누적) | P09, P10, P21 | ADR | `TODO` |
| **T18** | **REST · STOMP · Redis Streams 계약 고정** | `docs/api/` 정본 신규 작성: 4역할·경량 외주 마켓 반영, **발화 시각(`spokenAt`)** 필드 추가(ADR-0002 정합성), P06 구매자 정정/미구매자 주의 이벤트 포맷 확정 | P04, P06, T04, T11 | ADR / API 정본 | [event-contract-v0.md](../api/event-contract-v0.md) 초안 제안 |

---

## 3. 사후 정리할 기획 ADR 후보 (기획안 확정 후 작성)

이미 결정이 끝난 핵심 방향 전환은 발표·포트폴리오 근거로 [docs/adr/](../adr/README.md)에 남긴다.

1. **4역할 고정 및 경량 외주 마켓 채택** (대행사·브랜드 5역할 모델 제외, `P04·P05·P06`)
2. **판정 도메인 화장품 1개 한정 및 `ruleVersion` 확장 구조** (`P07`)
3. **AI 안전 원칙: 코드·규칙 우선, 돈·제재 운영자 승인, 감사 로그·롤백, 장애 격리** (`P10·P14·P15·P16`)
4. **AI 부가 기능 범위 조정: 시청자 Q&A·조사 에이전트·화면 감지 `가능하면(P1)` 분리** (`P08·P17·P18`)
5. **서비스 범위 경계 묶음: 모의 결제, 수동 규칙 갱신, 모바일 시연 기준, 검증 제외 경계** (`P12·P13·P22·P23` — TODO 확정 후 작성)
