# 0010. 채팅·경고 중계는 단일 STOMP에서 다중 Spring + Redis Pub/Sub(목표 1만 명)로 단계 확장한다

상태: 확정
날짜: 2026-12-22
결정한 사람: 김우진
관련: [#61 (T20)](https://github.com/pinn99k/final_jungle/issues/61), docs/product/decisions.md (T12, T18, T19, T20, T21), [ADR-0005](0005-tech-stack-and-repo-layout.md), [ADR-0006](0006-streaming-architecture.md), [ADR-0008](0008-session-cookie-auth.md), [ADR-0009](0009-infra-deployment-topology.md), [ADR-0011](0011-load-test-and-observability.md)

## 한 줄 요약
`12/30` MVP는 단일 Spring STOMP로 수직 흐름을 먼저 완성하고, `1/13` 검증 단계에서 ALB 뒤 Spring 2대 + Redis Pub/Sub 팬아웃으로 확장해 **가상 WebSocket(STOMP) 동시 연결 `1만 명`**과 Before/After 개선을 증명한다.

## 맥락
라이브 방송 중 대규모 시청자의 실시간 채팅, 한정 딜 잔여 수량 갱신, AI 경고 및 구매자 정정·미구매자 주의 알림을 낮은 지연으로 전달해야 한다.

기존 문서 간 동시 접속 목표치가 `5,000명`과 `1만 명 / 3만 명`으로 흩어져 있었고, 실제 영상 시청 세션과 앱 WebSocket 연결의 범위도 섞여 있었다. 인프라·중계 파트의 기술 증명과 4주 일정 사이에서 현실적이고 명확한 목표치와 확장 아키텍처를 고정해야 한다.

### 제약
- `12/30` MVP 1차 발표(약 8일 남음)까지 1채널 방송·채팅·구매·규칙 경고 수직 통과가 최우선이다.
- 실제 AWS IVS 영상 송출·시청 대규모 부하는 비용·할당량 제약으로 제외([ADR-0006](0006-streaming-architecture.md), [ADR-0011](0011-load-test-and-observability.md))하므로, 이 결정의 목표치는 **앱 서버 가상 WebSocket(STOMP) 동시 연결**에 한정한다.
- AI 분석 파이프라인 연동용 **Redis Streams**(`MAXLEN ~ 10000`, [ADR-0005](0005-tech-stack-and-repo-layout.md))와 인증용 **Spring Session + Redis**([ADR-0008](0008-session-cookie-auth.md))가 함께 도입된다.

## 판단 기준
1. `12/30` MVP 일정 지연 없이 핵심 흐름을 배포할 수 있는가
2. 단일 인스턴스 병목(Before) → 수평 확장·튜닝(After)의 정량 개선을 증명할 수 있는가
3. 4주 일정과 AWS 크레딧 USD 1,000 안에서 운영 복잡도를 통제할 수 있는가

## 선택지

### A. 단일 Spring STOMP (인메모리 심플 브로커) 유지 · 목표 5,000명
- 어떻게 동작하나: Spring 1대의 내장 STOMP 심플 브로커만으로 채팅과 알림을 중계한다.
- 장점: 추가 브로커 연동이 없어 구현이 가장 단순하고 홉(hop) 지연이 최소다.
- 단점: 단일 장애점(SPOF)이며 인스턴스 1대의 파일 디스크립터·메모리·CPU 한계를 넘기면 수평 확장이 불가능하다. 인프라·중계 파트의 기술 증명 임팩트가 약하다.
- 비용·난이도: 낮음 / 낮음.

### B. 단계적 다중화: MVP 단일 STOMP → 검증 시 Spring 2대 + Redis Pub/Sub 팬아웃 · 목표 1만 명 (선택)
- 어떻게 동작하나:
  1. **1단계 (`~12/30` MVP)**: 단일 Spring STOMP 인메모리 브로커로 `T18` 계약(예시: `/pub/broadcast/{id}/chat`, `/sub/broadcast/{id}/chat`, `/sub/broadcast/{id}/deal`, `/user/queue/alerts` — 최종 prefix·경로는 `T18` 확정)을 먼저 완성한다.
  2. **2단계 (`1/6~1/13` 검증)**: ALB(WebSocket 분산) 뒤 Spring 2대(`#1-a`, `#1-b`, [ADR-0009](0009-infra-deployment-topology.md))를 두고, 발행된 채팅·딜·경고 이벤트를 **Redis Pub/Sub**으로 전 노드에 팬아웃해 각 노드가 자신이 들고 있는 STOMP 세션에 전달한다.
  3. **Redis 역할 분리**: AI 파이프라인은 영속성·Consumer Group·재처리가 필요하므로 **Redis Streams**(`MAXLEN ~ 10000`)를, 실시간 채팅·알림 팬아웃은 초저지연·저오버헤드 브로드캐스트가 핵심이므로 **Redis Pub/Sub**을 사용한다.
- 장점: MVP 일정을 지키면서도, 단일 인스턴스 한계 측정 후 OS/JVM 튜닝 + 다중화 팬아웃으로 `1만 명`을 달성하는 명확한 Before/After 증명이 가능하다. 기존 Redis를 재사용해 신규 미들웨어를 늘리지 않는다.
- 단점: 다중화 시 [ADR-0008](0008-session-cookie-auth.md)의 `Spring Session + Redis` 세션 공유(및 세션 이벤트용 Redis Keyspace Notification)가 전제되어야 하고, 개인 알림(`/user/queue/alerts`) 팬아웃 라우팅 설계가 추가된다.
- 비용·난이도: 낮음(검증 시 `#1-b` EC2 1대 추가) / 중간.

### C. 외부 전용 브로커(RabbitMQ STOMP Relay / Kafka) 도입 · 목표 3만 명
- 어떻게 동작하나: Spring 외부에 RabbitMQ 또는 Kafka 클러스터를 두고 브로커 역할을 위임한다.
- 장점: 대규모 팬아웃·메시지 내구성·라우팅 기능이 가장 강력하다.
- 단점: 4주 일정에 신규 미들웨어 구축·운영·모니터링 부담이 크며, `3만 명` 가상 부하 생성을 위한 k6 노드 다중화 비용도 과도하다.
- 비용·난이도: 높음 / 높음.

### 비교
| 기준 | A. 단일 STOMP (5,000명) | B. 단계적 Spring 2대 + Redis Pub/Sub (1만 명) | C. RabbitMQ/Kafka (3만 명) |
|---|---|---|---|
| `12/30` MVP 속도 | 최상 | 최상 (1단계 단일 시작) | 나쁨 |
| 수평 확장·Before/After 증명 | 불가 | 최적 | 과스펙 |
| 운영·학습 부담 (4주) | 최소 | 적정 (기존 Redis 활용) | 과다 |

## 결정
B를 고른다. MVP 속도를 해치지 않으면서도, `1만 명` 가상 WebSocket 동시 연결을 기준으로 **단일 인스턴스 병목 → 커널(`ulimit -n`, `somaxconn`)·JVM 튜닝 + Spring 2대·Redis Pub/Sub 팬아웃**의 단계적 개선을 증명할 수 있기 때문이다.
- A는 수평 확장과 고가용성 증명이 빠지므로 탈락한다.
- C는 4주 프로젝트 일정과 AWS 크레딧 대비 미들웨어·부하 생성기 오버헤드가 과도해 탈락한다.

## 트레이드오프
- **At-most-once 전달 및 재연결 보완**: Redis Pub/Sub은 메시지를 영속 저장하지 않으므로 순단 시 순간 채팅·알림이 유실될 수 있다. 재연결 시 최근 채팅·활성 경고·딜 잔여 수량은 REST로 재동기화하고, 구매자 정정 안내는 주문 상세 DB에 영구 저장(`plan.md §4.2`)하며, 클라이언트에서 이벤트 ID 기준으로 중복 표시를 방지한다.
- **세션 공유·개인 알림 제약**: 다중 Spring 전환 전 [ADR-0008](0008-session-cookie-auth.md)의 `Spring Session + Redis` 공유 및 세션 종료 이벤트 연동(`enableIndexingAndEvents = true`, ElastiCache 파라미터 그룹 `notify-keyspace-events=Egx` 설정 포함)을 검증해야 하며, 개인 알림(`/user/queue/alerts`)은 Pub/Sub 수신 후 해당 사용자 세션 보유 노드만 전달하는 매핑이 필요하다.
- **3만 명 확장 제외**: 공식 목표치는 **가상 WebSocket 동시 연결 `1만 명`**으로 단일화하고, `3만 명`은 범위에서 제외한다.
- **Pub/Sub만 끊긴 경우**: Spring과 Redis 사이만 순단되면 브라우저의 WebSocket은 살아 있어 위 재연결 절차가 시작되지 않는다. 각 Spring은 Redis 구독이 복구되면 자신에게 붙은 클라이언트에 재동기화 신호를 보내고, 클라이언트는 같은 REST 재동기화를 실행한다. 신호 형식은 `T18`에서 정한다.

## 검증
- EC2 `#3`(k6)에서 가상 WebSocket(STOMP) 동시 연결을 `1,000 → 5,000 → 10,000`으로 단계 증가시키며 채팅·딜·경고 팬아웃 부하를 인가한다(세션 쿠키·CSRF 처리 포함, [ADR-0008](0008-session-cookie-auth.md)).
- 튜닝과 다중화의 효과를 구분하기 위해 **① 단일 Spring → ② 단일 Spring + OS/JVM 튜닝 → ③ Spring 2대 + Redis Pub/Sub + 같은 튜닝** 세 단계를 같은 부하로 잰다. 비교 지표:
  - 동시 연결 유지율 `≥ 99%` `[목표치]`
  - 메시지 발행 → 구독 수신 `p95` 지연 및 에러율 (목표값: 우진 확정 대기)
  - 초당 발행 메시지 수와 방별 연결 수 (목표값: 우진 확정 대기). `1만 명`이 한 방에 있으면 채팅 1건이 전송 1만 건이 되므로 연결 수만으로는 부하를 설명할 수 없다.
  - 인스턴스별 CPU·Heap·GC·Redis Pub/Sub 및 세션 조회 지연(Grafana 기록)
- AI 강등·WebSocket 재연결 시 REST 재동기화 및 이벤트 ID 기반 중복 표시 방지 동작을 확인한다. WebSocket은 유지한 채 Redis 연결만 끊었다 복구해 놓친 알림이 다시 표시되는지도 확인한다.

## 다시 볼 조건
- `1/6` 서비스 체험 세션 이후 P0 기능 결함이 많이 남아 다중화 공수가 부족하면, 단일 Spring 튜닝 기준 `5,000명`을 1차 확보한 뒤 다중화(`1만 명`)를 후속 진행한다.
- 단일 Redis가 Streams·Pub/Sub·세션·재고 동시 부하에서 CPU 70%를 넘기면 세션/캐시·Streams·Pub/Sub용 Redis 인스턴스를 분리한다.

## 참고
- [이슈 #61 (T20)](https://github.com/pinn99k/final_jungle/issues/61)
- [docs/product/decisions.md](../product/decisions.md) (`T12`, `T18`, `T19`, `T20`)
- [ADR-0008 (세션 쿠키 인증)](0008-session-cookie-auth.md) · [ADR-0009 (인프라 배치)](0009-infra-deployment-topology.md)
