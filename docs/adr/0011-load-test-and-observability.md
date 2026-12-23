# 0011. 부하 검증은 k6·Prometheus/Grafana 기반 7대 지표로 단일화하고 IVS 대규모 영상 부하는 제외한다

상태: 제안
날짜: 2026-12-22
결정한 사람: 김우진 (민기·도영 공동)
관련: [#62 (T21)](https://github.com/pinn99k/final_jungle/issues/62), docs/product/decisions.md (T01, T10, T12, T19, T20, T21), docs/product/plan.md §7, [ADR-0003](0003-violation-categories.md), [ADR-0004](0004-functional-cosmetics-handling.md), [ADR-0006](0006-streaming-architecture.md), [ADR-0008](0008-session-cookie-auth.md), [ADR-0009](0009-infra-deployment-topology.md), [ADR-0010](0010-realtime-chat-fanout.md)

## 한 줄 요약
부하·관측 도구를 **k6 + Prometheus/Grafana(앱·부하) + AWS CloudWatch(IVS·ALB·비용)**로 통일하고, 과금·할당량 부담이 큰 **AWS IVS 대규모 영상 송출·시청 부하 테스트는 제외**하며, 발표용 **핵심 증명 7대 지표**를 단일화한다.

## 맥락
기획안과 파트별 초안 문서 사이에 동시 접속 목표(`5,000` vs `1만` vs `3만`), 다채널 규모(`10` vs `30`), 모니터링 도구(`Prometheus/Grafana` vs `CloudWatch`)가 제각각이었다.

특히 AWS IVS 실제 영상 송출·시청 세션을 수천~수만 단위로 직접 부하 테스트하면 시간당 영상 송출·전송 과금이 AWS 크레딧(USD 1,000)을 빠르게 소진하며 리전 기본 할당량 제약도 존재한다([ADR-0006](0006-streaming-architecture.md)). 팀이 직접 구현하고 증명해야 할 대상(AI 실시간 파이프라인, 커머스 동시성, 대규모 채팅·알림 중계, 장애 격리)에 맞춘 단일 검증 기준과 도구 합의가 필요하다.

### 제약
- AWS 크레딧 USD 1,000 내 전체 개발·체험·부하 검증·발표 완료.
- `1/12` AWS 오피스 아워 및 `1/13` 폴리싱 결과 발표에서 정량 지표와 시각화 근거 제시 필수.
- 측정 오염 방지를 위해 부하 생성기와 모니터링은 별도 EC2 `#3`에서 실행한다([ADR-0009](0009-infra-deployment-topology.md)).

## 판단 기준
1. AWS 크레딧을 불필요하게 소모하지 않고 프로젝트 핵심 기술 챌린지를 정량 증명하는가
2. 발표·시연 화면(`plan.md §9`)에 바로 보여줄 수 있는 실시간 대시보드가 확보되는가
3. 백엔드·AI·인프라·미디어 파트가 하나의 수치 기준과 도구로 협업할 수 있는가

## 선택지

### A. AWS CloudWatch 단독 + 실제 IVS 대규모 영상 송출·시청 부하 포함
- 어떻게 동작하나: AWS 기본 메트릭만으로 관측하고, IVS 실제 시청 세션을 대량 생성해 영상까지 일괄 부하 테스트한다.
- 장점: AWS 콘솔 한 곳에서 인프라 지표를 볼 수 있다.
- 단점: IVS 대규모 영상 부하 비용이 USD 1,000 크레딧을 위협하며, k6·앱 커스텀 메트릭(히스토그램 p95, Before/After 대시보드) 시각화 유연성이 떨어진다.
- 비용·난이도: 매우 높음(IVS 과금) / 중간.

### B. k6 + Prometheus/Grafana(앱·부하) + CloudWatch(관리형·비용) 이원화 · IVS 대규모 영상 부하 제외 (선택)
- 어떻게 동작하나:
  1. **관측·부하 스택 역할 분리**:
     - **k6 (`#3`)**: HTTP REST(한정 딜·50만 상품)와 WebSocket/STOMP(가상 1만 채팅) 부하를 단일 JS 스크립트로 실행하고 Prometheus Remote Write로 실시간 전송한다([ADR-0008](0008-session-cookie-auth.md)의 세션 쿠키·CSRF 토큰 처리 포함).
     - **Prometheus + Grafana (`#3`)**: Spring Actuator(`:8081`, 내부 보안그룹 전용)·Node/Redis/RDS Exporter·AI 단계별 지연 지표를 수집·시각화한다(특히 세션·Pub/Sub·Streams·재고가 집중되는 Redis CPU/메모리/지연 병목 여부를 상시 관측).
     - **AWS CloudWatch + Budgets**: AWS 관리형 리소스(IVS·ALB·RDS·ElastiCache) 기본 지표와 예산 경보(50%·80%)만 담당한다.
  2. **IVS 대규모 영상 부하 제외**: 대규모 영상 배포는 관리형 AWS IVS에 위임했으므로 대규모 영상 송출·시청 부하는 수행하지 않는다([ADR-0006](0006-streaming-architecture.md)과 일치). 대신 다채널 AI 파이프라인 부하는 **실제 라이브 1~3채널 + Mock 전사 스트림 10채널 동시 재생**(영상·STT 과금 0원)으로 검증한다.
  3. **핵심 증명 7대 지표 단일 기준표**:

| # | 영역 (주 담당) | 검증 시나리오 | 핵심 목표 수치 |
|---|---|---|---|
| 1 | **실시간 지연** (도영·국환) | 발화 종료 → STT → 1~3단계 판정 → 화면 경고 | 구간별 계측 및 전체 `p95 ≤ 5초` `[목표치]` |
| 2 | **AI 정확도·비용** (도영) | 화장품 위반 정답셋(P09 6종·P11 기능성 경계 포함) 평가 · 2단계 분류기 전후 비교 | 재현율 `≥ 90%` `[목표치: T09 확정]`, 유형별 F1·정상 오탐률·LLM 호출 절감률 실측 |
| 3 | **다채널 AI** (도영·우진) | 실제 1~3채널 + Mock 전사 스트림 동시 재생 | **10채널 동시**. 실제 채널은 발화 종료 → 경고 `p95 ≤ 5초` `[목표치]`, Mock 전사는 STT를 건너뛰므로 **전사 입력 → 경고** 구간으로 따로 측정 *(목표값: T03 확정 대기, 30채널은 여유 시 탐색)* |
| 4 | **한정 딜 동시성** (민기) | 한정 재고 동시 구매 + `Idempotency-Key` 중복 요청 | **초과판매 `0` · 중복 결제 `0`** 재고 100개 · 동시 사용자 1,000명 · 요청 5,000건 `[제안값]`, 구매 응답 `p95 ≤ 1초` `[목표치]` *([ADR-0013](0013-limited-deal-concurrency.md))* |
| 5 | **50만 상품 검색** (민기) | Offset vs 커서(No-Offset) + `pg_trgm` 인덱스 비교 | 개선 전후 조회·검색 **`p95` 지연 단축** 실측 |
| 6 | **채팅·알림 중계** (우진) | 가상 WebSocket(STOMP) 동시 연결·팬아웃 부하 | **`1만 명`** 동시 연결 유지(`≥ 99%` `[목표치]`) · Before/After `p95` |
| 7 | **AI 장애 격리** (우진·도영) | 부하 중 AI 지연 주입·강제 중단 시뮬레이션 | 방송·주문·채팅 무중단 + **규칙 단독 모드 강등·복구** 시간 계측 |

- 장점: IVS 과금 리스크를 원천 차단하면서도 서비스 핵심 7대 영역을 재현 가능한 스크립트와 Grafana 대시보드로 일관되게 증명한다.
- 단점: 관측 도구가 Grafana와 CloudWatch 두 곳으로 나뉜다.
- 비용·난이도: 낮음(`#3` `t3.medium` 테스트 기간 중심 가동) / 중간.

### C. JMeter + ELK/Pinpoint 풀스택 구축
- 어떻게 동작하나: JMeter 분산 부하와 ELK·Pinpoint 분산 추적을 구축한다.
- 장점: 요청 단위 분산 추적 깊이가 높다.
- 단점: 4주 일정에 ELK/Pinpoint 메모리·구축 비용이 과도하고, WebSocket 부하 스크립트 코드 리뷰·버전 관리가 k6보다 불편하다.
- 비용·난이도: 높음 / 높음.

### 비교
| 기준 | A. CloudWatch + IVS 영상 부하 | B. k6·Prometheus/Grafana + IVS 부하 제외 | C. JMeter + ELK/Pinpoint |
|---|---|---|---|
| AWS 크레딧 안전성 | 나쁨 (IVS 과금 급증) | 좋음 (영상 부하 비용 0) | 보통 (모니터링 EC2 과다) |
| 발표용 실시간 시각화 | 제한적 | 최적 (Grafana 1화면) | 좋음 |
| 4주 내 구축·재현성 | 보통 | 높음 (JS 스크립트 Git 관리) | 낮음 |

## 결정
B를 고른다. 영상 대규모 배포는 AWS IVS로 위임한 만큼, 팀의 검증 리소스와 크레딧을 **우리가 직접 만든 영역(AI 파이프라인·커머스 동시성·WebSocket 중계·장애 격리)**의 정량 증명에 집중하는 것이 합리적이다.
- A는 IVS 부하 과금 리스크와 앱 커스텀 계측 한계로 탈락한다.
- C는 4주 일정 대비 관측 인프라 구축·유지 비용이 과도해 탈락한다.

## 트레이드오프
- **실제 대규모 영상 재생 미검증**: 수천 명 동시 IVS 영상 재생은 실측하지 않는다. 발표에서는 실제 소수 채널 영상 지연 실측치와 가상 WebSocket/API 부하 수치를 명확히 구분해 제시한다.
- **관측 창구 이원화**: 인프라 관리형 지표는 CloudWatch, 앱·부하 계측은 Grafana로 분리하되 발표·시연용 메인 화면은 Grafana로 통일한다.
- **Mock 전사도 LLM 비용은 발생**: 영상·STT 과금은 없지만 3단계 LLM을 실제로 호출하면 채널 수와 반복 횟수만큼 비용이 든다. 시험 전 호출 상한을 정한다.

## 검증
- `1/6` 체험 세션 전 EC2 `#3`에 Prometheus·Grafana·k6 연동 및 기본 대시보드 동작을 확인한다.
- k6는 `k6/websockets`로 VU 1개가 여러 연결을 열게 하고, 작은 규모에서 메모리를 먼저 잰 뒤 늘린다. [k6 문서](https://grafana.com/docs/k6/latest/testing-guides/running-large-tests/)는 단순 시험에서 VU당 약 1~5MB를 안내하므로, 연결마다 VU 1개를 쓰면 `1만` 연결에 10~50GB가 필요해 `t3.medium`(4GB)에 맞지 않는다.
- 모든 k6 스크립트를 저장소에 커밋해 팀원 누구나 동일 조건으로 재현할 수 있게 한다.
- `1/12` AWS 오피스 아워 전 7대 지표 1차 실측 및 비용 사용량을 점검하고, `1/13` 폴리싱 결과 발표에서 최종 Before/After 수치를 제시한다.

## 다시 볼 조건
- `T09`(정답셋 목표치)·`T13`(한정 딜 부하 요청 건수)·`T10`(AI 서버 다운 시 1단계 규칙 실행 위치) 확정 시 7대 지표 표의 세부 조건을 동기화한다.
- 부하 테스트 중 [ADR-0008](0008-session-cookie-auth.md)의 Redis 세션 조회가 병목으로 확인되면 Redis 인스턴스 분리 또는 인증 방식 재검토를 즉시 트리거한다.
- k6 단일 노드(`t3.medium`)가 `1만` WebSocket 연결 생성 시 메모리·ephemeral port·CPU 한계에 도달하면 `#3`을 일시 스케일업(`c6i.xlarge`)하거나 부하 생성 노드를 2대로 임시 분리한다.

## 참고
- [이슈 #62 (T21)](https://github.com/pinn99k/final_jungle/issues/62)
- [docs/product/plan.md](../product/plan.md) §7 검증 계획, §9 시연 흐름
- [docs/product/decisions.md](../product/decisions.md) (`T10`, `T20`, `T21`)
- [ADR-0006 (영상 송출)](0006-streaming-architecture.md) · [ADR-0009 (인프라 배치)](0009-infra-deployment-topology.md) · [ADR-0010 (채팅 중계)](0010-realtime-chat-fanout.md)
