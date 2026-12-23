# 앱 간 연동 계약 v0 (초안)

상태: 초안  
작성일: 2026-12-22 · 관련: 이슈 `#59` (`T18`), [ADR-0002](../adr/0002-correction-timing.md), [ADR-0003](../adr/0003-violation-categories.md), [ADR-0004](../adr/0004-functional-cosmetics-handling.md), [ADR-0005](../adr/0005-tech-stack-and-repo-layout.md), [ADR-0007](../adr/0007-audio-split-path.md), [ADR-0008](../adr/0008-session-cookie-auth.md), [ADR-0009](../adr/0009-infra-deployment-topology.md), [ADR-0010](../adr/0010-realtime-chat-fanout.md), [ADR-0013](../adr/0013-limited-deal-concurrency.md), [ADR-0016](../adr/0016-order-state-and-transaction-boundary.md)

## 목차
1. [공통 규약 (경로 · 인증 · 시각 · 진화 규칙)](#1-공통-규약)
2. [상품 스냅샷 계약 (`backend → Redis → ai-engine`)](#2-상품-스냅샷-계약)
3. [Redis Streams 계약 (`ai-engine ↔ backend`)](#3-redis-streams-계약)
4. [STOMP 토픽 및 권한 계약 (`backend ↔ frontend`)](#4-stomp-토픽-및-권한-계약)
5. [공통 REST 응답 및 재동기화 규약](#5-공통-rest-응답-및-재동기화-규약)
6. [합의가 필요한 점](#6-합의가-필요한-점)

---

## 1. 공통 규약

- **단일 도메인 경로 분기 (`ADR-0008`, `ADR-0009`):**
  - `/*` → 프론트엔드 정적 파일 (Nginx)
  - `/api/*` → `backend` REST API
  - `/ws` → `backend` STOMP WebSocket
  - `/stt-ws/*` → `ai-engine` 쇼호스트 분석용 PCM 음성 WebSocket (`ADR-0007`). 인증 방식은 [6장](#6-합의가-필요한-점) 참고
- **인증 · 보안 (`ADR-0008`):** 단일 도메인 세션 쿠키(`HttpOnly; Secure; SameSite=Lax`)로 REST와 `/ws`를 함께 인증한다. 상태 변경 REST(`POST`, `PATCH`, `DELETE`)와 STOMP `CONNECT`에는 CSRF 토큰 헤더(`X-XSRF-TOKEN`)를 포함한다.
- **시각 규약:** 모든 서버 간 이벤트·API 시각은 **UTC ISO-8601 밀리초**(`2026-12-22T04:30:05.120Z`)로 통일한다. 화면 표시 시점에만 프론트가 KST로 변환한다.
- **계약 진화 (`v0 → v1`):** 새 필드 추가(`Additive Change`)는 수신 측이 모르는 필드를 무시(`FAIL_ON_UNKNOWN_PROPERTIES = false`)하는 전제로 허용한다. 기존 필드 이름·타입 변경(`Breaking Change`)은 이 문서와 영향받는 앱 코드를 같은 PR에서 수정하고 해당 담당자 리뷰를 받는다.

---

## 2. 상품 스냅샷 계약 (`backend → Redis → ai-engine`)

`ai-engine`은 RDS(PostgreSQL)에 직접 접속하지 않는다(`ADR-0005`, `ADR-0009`). 방송이 `LIVE`로 시작될 때, 현재 판매 상품이 전환될 때, 방송 중 그 상품의 정보(가격·조건·기능성 상태 등)가 수정될 때 `backend`가 공식 상품 컨텍스트 스냅샷을 Redis에 기록한다.

- **Redis Key:** `broadcast:{broadcastId}:product-context` (`TTL: 6시간`)
- **캐시 미스 폴백:** Redis에 키가 없으면 `ai-engine`이 내부 읽기 API `GET /internal/broadcasts/{broadcastId}/product-context`를 1회 호출한다. `/internal/*`은 ALB에 연결하지 않고, 보안그룹에서 AI 서버(`tcomuse-sg-ai`)의 `:8080` 접근만 추가로 연다([infra/README.md](../../infra/README.md)).

```json
{
  "broadcastId": 42,
  "productId": 101,
  "productName": "히알루론 수분 앰플 50ml",
  "price": 29900,
  "functionalStatus": "VERIFIED_NON_FUNCTIONAL",
  "functionalCertifications": [],
  "verifiedClaimScope": null,
  "ingredients": ["히알루론산", "판테놀"],
  "discountConditions": "방송 중 한정 100개",
  "updatedAt": "2026-12-22T04:20:00.000Z"
}
```

- `functionalStatus` (`ADR-0004`): `VERIFIED_FUNCTIONAL` | `VERIFIED_NON_FUNCTIONAL` | `UNKNOWN`
  - `functionalCertifications`는 확인된 일반 제품이면 `[]`, `UNKNOWN`이면 `null`이다. 둘을 같은 뜻으로 처리하지 않는다.
  - `UNKNOWN` 상품에서 기능성 관련 발언이 감지되면 위반을 단정하지 않고 `reviewRequired: true`로 전달한다.

---

## 3. Redis Streams 계약 (`ai-engine ↔ backend`)

### 3.1 스트림 키 · Consumer Group · 장애 격리
- **판정 결과 (`ai-engine → backend`):** `stream:analysis:results` · Consumer Group: `spring-handlers`
- **채팅 분석 요청 (`backend → ai-engine`):** `stream:analysis:requests` · Consumer Group: `ai-workers`
- **메모리 상한:** 모든 `XADD`에 `MAXLEN ~ 10000`을 적용한다.
- **장애 격리:** `backend`가 `stream:analysis:requests`로 `XADD`할 때 타임아웃·예외가 나도 로그만 남기고 채팅·주문 트랜잭션을 롤백하지 않는다. *(AI 서버 다운 시 채팅 1차 금칙어를 Spring에 이중화할지는 `T10`에서 결정한다.)*
- **멱등성:** `backend`는 `eventId` 기준으로 이미 처리한 이벤트를 무시(DB `event_id` 유니크 제약)한 뒤 `XACK`를 보낸다.

### 3.2 겉봉투 (평탄 5필드, 모두 문자열)
| 필드 | 설명 | 예시 |
|---|---|---|
| `eventId` | 이벤트 고유 ID (ULID/UUID, 멱등성 키) | `"01JGQ9K8M2N3P4Q5R6S7T8V9W0"` |
| `eventType` | 이벤트 유형 | `"STT_JUDGMENT_RESULT"` \| `"CHAT_JUDGMENT_RESULT"` \| `"CHAT_MESSAGE"` \| `"ANALYSIS_GAP"` |
| `broadcastId` | 방송 ID (문자열) | `"42"` |
| `timestamp` | 스트림 발행 시각 (UTC ISO-8601) | `"2026-12-22T04:30:05.520Z"` |
| `payload` | 아래 본문 JSON을 직렬화한 문자열 | `"{...}"` |

### 3.3 `payload` — 발화 판정 결과 (`eventType = "STT_JUDGMENT_RESULT"`)
```json
{
  "broadcastSessionId": "sess-42-01",
  "utteranceId": "utt-42-0019",
  "productId": 101,
  "spokenAt": "2026-12-22T04:30:05.120Z",
  "judgedAt": "2026-12-22T04:30:05.520Z",
  "stage": "RULE",
  "ruleVersion": "v2026.12.22-1",
  "criterionIds": ["C02"],
  "violationTypes": ["MEDICAL_MISCONCEPTION"],
  "severity": "HIGH",
  "reviewRequired": false,
  "utteranceText": "바르면 피부 재생됩니다",
  "reason": "화장품을 의약품·신체 구조 개선 효능으로 오인하게 하는 표현 후보입니다.",
  "lawRef": "화장품법 제13조 제1항 제1호",
  "alternative": "피부 컨디션 관리에 도움을 줍니다"
}
```

- **`spokenAt`:** 해당 발화가 **끝난 시각**이다. 지연 목표(발화 종료 → 경고 p95 5초)를 재는 기준이고, 플레이어는 이 시각이 재생될 때 안내를 띄운다(`ADR-0002`). 브라우저의 음성 캡처 시각을 기준으로 계산하며 서버 도착 시각을 쓰지 않는다.
- **`productId`:** 발언 당시 소개하던 상품 ID. 알 수 없으면 `null`이다(시청자 안내 처리는 4.2).
- **`violationTypes` (6종 코드 배열, `ADR-0003`):** `MEDICAL_MISCONCEPTION` · `EXPERIENCE_CLAIM` · `UNSUPPORTED_SUPERLATIVE` · `SPEC_MISMATCH` · `PROFANITY_SLANDER` · `CONDITION_OMITTED`
- **`criterionIds`:** `ai-engine/app/data/criteria.json`의 세부 기준 ID 배열(예: `["C01", "C02"]`)
- **`stage`:** `RULE` | `CLASSIFIER` | `LLM_RAG`
- **`severity`:** `LOW` | `MEDIUM` | `HIGH`
- **`reviewRequired`:** `true`이면 시청자 자동 정정 배너를 쏘지 않고 운영자 검토함(`/sub/admin/alerts`)으로만 보낸다.

### 3.4 `payload` — 채팅 분석 요청/결과 (`CHAT_MESSAGE` · `CHAT_JUDGMENT_RESULT`)
- **요청 (`CHAT_MESSAGE`):** `{"chatMessageId": 9012, "memberId": 7, "message": "...", "sentAt": "...Z"}`
- **결과 (`CHAT_JUDGMENT_RESULT`):** `{"chatMessageId": 9012, "action": "HIDE", "violationTypes": ["PROFANITY_SLANDER"], "severity": "HIGH", "reason": "...", "judgedAt": "...Z"}` (`action`: `NONE` | `HIDE`)

### 3.5 `payload` — 미검증 구간 (`eventType = "ANALYSIS_GAP"`)
- `{"broadcastSessionId": "sess-42-01", "gapStartedAt": "...Z", "gapEndedAt": "...Z", "reason": "STT_DISCONNECTED"}` (`reason`: `AUDIO_LOST` | `STT_DISCONNECTED`)
- 이 구간은 "위반 없음"이 아니라 **"검사하지 못함"**이다(`ADR-0007`). `backend`는 운영자 화면에 표시하고 정상 판정으로 집계하지 않는다.
- STT가 빠뜨린 말은 아직 알아챌 수 없으므로(`ADR-0012`), 이 이벤트가 없다고 모든 발화를 검사했다는 뜻은 아니다.

---

## 4. STOMP 토픽 및 권한 계약 (`backend ↔ frontend`)

### 4.1 토픽 및 역할별 접근 규칙 (`ADR-0008`, `ADR-0010`)
- **기본은 모두 거부하고 아래 표의 경로만 연다**([Spring Security 예시](https://docs.spring.io/spring-security/reference/servlet/integrations/websocket.html)). 클라이언트의 `SEND`는 `/pub/**`만 허용한다. `/sub/**` · `/topic/**` · `/queue/**`뿐 아니라 **`/user/**`로 보내는 것도 거부**해야 다른 사용자에게 가짜 경고를 보낼 수 없다.
- `SUBSCRIBE`도 표에 있는 경로만 허용한다. 개인 알림은 `/user/queue/alerts`로만 구독하고 `/queue/**` 직접 구독은 거부한다.
- **연결(`CONNECT`)은 비로그인도 허용한다**(`ADR-0008`의 비로그인 시청). 위 예시의 `nullDestMatcher().authenticated()`를 그대로 쓰면 비로그인 시청자가 연결부터 막히므로, `CONNECT`는 열고 로그인 확인은 경로별로 한다. CSRF 토큰은 비로그인 연결에도 필요하다.
- 비로그인은 방송 전체 경로 3개(`/chat`, `/deal`, `/alerts`)의 구독만 할 수 있다. `SEND`와 `/user/queue/alerts`, `/sub/admin/alerts`는 거부한다.
- **CSRF 토큰은 `CONNECT`의 `X-XSRF-TOKEN` 헤더로 보낸다.** 값은 REST와 같은 쿠키에서 읽는다([auth.md](auth.md)). 로그인할 때 바뀌므로 연결할 때마다 새로 읽는다. 없거나 다르면 `FORBIDDEN`으로 거부한다.
- **누구로 연결됐는지는 서버가 알려 준다.** 로그인한 연결이면 `CONNECTED`의 `user-name` 헤더에 회원 ID를 담는다. 화면은 이 값이 있을 때만 `/user/queue/alerts`를 구독한다.
- 세션이 끝나면(로그아웃, 만료, 계정 정지) 서버가 그 세션의 연결을 닫는다. 화면은 비로그인으로 다시 연결한다.
- 거부하면 `ERROR` 프레임의 `message`에 5장의 에러 코드(`UNAUTHORIZED`, `FORBIDDEN`)를 담아 보내고 **연결을 끊는다.** 연결된 뒤에 `FORBIDDEN`(볼 수 없는 주소)을 받으면 화면은 다시 연결하지 않는다. 이유는 [ADR-0017](../adr/0017-websocket-connection-lifecycle.md)에 있다.

| STOMP 경로 | 방향 | 허용 권한 | 전달 이벤트 (`type`) |
|---|---|---|---|
| `/pub/broadcast/{id}/chat` | 클라 → 서버 | 로그인 사용자 + 채팅 제한 미해당 | 채팅 메시지 발송 |
| `/sub/broadcast/{id}/chat` | 서버 → 방송 전체 | 방송 시청자 (비로그인 포함) | `CHAT_MESSAGE`, `CHAT_HIDDEN`, `CHAT_RESTORED` |
| `/sub/broadcast/{id}/deal` | 서버 → 방송 전체 | 방송 시청자 (비로그인 포함) | `DEAL_STOCK_UPDATED`, `PRODUCT_CHANGED` |
| `/sub/broadcast/{id}/alerts` | 서버 → 방송 전체 | 방송 시청자 (비로그인 포함) | `VIEWER_ALERT`, `RESYNC_REQUIRED` |
| `/user/queue/alerts` | 서버 → 본인 1명 | 로그인 본인 | `HOST_WARNING`(서버가 해당 방송 진행자에게만 전송), `PURCHASE_CONFIRMED`, `RESYNC_REQUIRED` |
| `/sub/admin/alerts` | 서버 → 운영자 전체 | **`ADMIN` 전용** | `ADMIN_INCIDENT`, `AI_STATUS_CHANGED`, `RESYNC_REQUIRED` |

### 4.2 공통 STOMP 메시지 봉투
```json
{
  "type": "VIEWER_ALERT",
  "broadcastId": 42,
  "timestamp": "2026-12-22T04:30:05.600Z",
  "data": {
    "eventId": "01JGQ9K8M2N3P4Q5R6S7T8V9W0",
    "spokenAt": "2026-12-22T04:30:05.120Z",
    "productId": 101,
    "violationTypes": ["MEDICAL_MISCONCEPTION"],
    "severity": "HIGH",
    "lawRef": "화장품법 제13조 제1항 제1호",
    "buyerMessage": "구매하신 상품 방송에서 '피부 재생' 표현이 정정되었습니다. 공식 정보와 주문 내역을 확인해 주세요.",
    "viewerMessage": "방금 발언('피부 재생')은 화장품법 기준 과장 우려 표현입니다. 공식 상품 정보를 확인해 주세요."
  }
}
```

- **시청자 분기:** `/sub/broadcast/{id}/alerts`로 `buyerMessage`와 `viewerMessage`를 1회 브로드캐스트하고, 프론트가 **알림의 `productId`를 샀는지**(`hasPurchased`)에 따라 배너를 분기한다. 지금 소개 중인 상품이 아니라 발언 당시 상품이 기준이다.
  - `hasPurchased`는 알림의 `productId`가 본인의 `purchasedProductIds`에 있을 때만 참이다. 이 목록은 그 방송에서 산 상품 중 `PAID` 주문이 있는 것이며([ADR-0016](../adr/0016-order-state-and-transaction-boundary.md)), `/sync`로 받고 `PURCHASE_CONFIRMED`(`data: {"orderId": 501, "productId": 101}`)가 오면 추가한다. 주문을 취소하면 뺀다.
  - 비로그인 시청자는 항상 `viewerMessage`를 본다.
  - `productId`가 `null`(발언 당시 상품을 알 수 없음)이면 `buyerMessage`도 `null`로 보내고 모두에게 `viewerMessage`를 보여준다. 어떤 상품의 정정인지 모르므로 주문 상세 이력에도 붙이지 않는다.
- **잔여 수량 순서:** `DEAL_STOCK_UPDATED`의 `data`는 `{"dealId": 7, "remaining": 42, "version": 58}`이다. `version`은 딜 재고가 바뀔 때마다 DB에서 1씩 커진다. 프론트는 가진 값보다 `version`이 작거나 같으면 버린다. `/sync` 응답에도 같은 값을 담는다.
- **쇼호스트 경고 격리:** `HOST_WARNING`은 공통 방으로 보내지 않는다. `/user/queue/alerts` 주소에는 방송 ID가 없어 구독할 때 방송을 확인할 수 없으므로, **보낼 때 서버가 그 방송의 진행자를 찾아** 그 사용자에게만 보낸다. 방송을 의뢰한 기업은 받지 않는다.
- **Redis Pub/Sub 복구 재동기화 (`ADR-0010`):** Spring과 Redis Pub/Sub 연결이 끊겼다가 복구되면 Spring은 연결된 클라이언트에 `type: "RESYNC_REQUIRED"`(`data: { "reason": "PUBSUB_RECOVERED" }`)를 전송하고, 클라이언트는 아래 REST 재동기화를 호출하며 `eventId`로 중복 표시를 막는다.
  - 여러 경로에서 신호를 받아도 재동기화는 **한 번만** 하고, 호출 전 **0~5초 `[제안값]` 무작위로 기다린다.** 기다리지 않으면 동시 연결 1만 명이 같은 순간에 REST를 호출한다.
  - 운영자 화면은 `/sync` 대신 미처리 사건 목록을 다시 조회한다(경로는 운영 관제 구현 PR에서 추가).

---

## 5. 공통 REST 응답 및 재동기화 규약

- **공통 JSON 응답:**
  - 성공: `{"success": true, "data": {}, "error": null}`
  - 실패: `{"success": false, "data": null, "error": {"code": "OUT_OF_STOCK", "message": "재고가 부족합니다."}}`
- **최소 공통 에러 코드:** `400 VALIDATION_ERROR` · `401 UNAUTHORIZED` · `403 FORBIDDEN` · `404 NOT_FOUND` · `409 OUT_OF_STOCK | IDEMPOTENCY_KEY_REUSED | INVALID_STATE` · `500 INTERNAL_ERROR` · `503 RETRY_LATER`
- **중복 방지 헤더:** 주문·결제 등 비멱등 변경 요청에는 `Idempotency-Key` (UUID) 헤더를 포함한다. [ADR-0013](../adr/0013-limited-deal-concurrency.md)에 맞춰 아래처럼 응답한다.
  - 같은 키 + 같은 내용: 오류가 아니라 **기존 주문을 성공으로** 응답한다.
  - 같은 키 + 다른 상품·수량: `409 IDEMPOTENCY_KEY_REUSED`.
  - 재고 잠금 대기 시간 초과: `503 RETRY_LATER`. 프론트는 자동으로 재시도하지 않고, 사용자가 다시 누르면 **같은 키로** 보낸다.
- **구매 응답 ([ADR-0016](../adr/0016-order-state-and-transaction-boundary.md)):** 구매 요청 한 번에 주문과 결제를 함께 처리하므로 결제 요청을 따로 두지 않는다. 주문이 만들어졌으면 결제 결과와 상관없이 성공 형식으로 `data`에 `orderId`, `status`, `cancelReason`을 담는다.
  - `PAID`: 구매 완료. `PENDING_PAYMENT`: 결제 확인 중(주문 상세를 다시 조회). `CANCELLED` + `PAYMENT_FAILED`: 결제 거절.
  - **키를 바꾸는 때:** 결과를 받지 못했거나(연결 끊김) `503`이면 같은 키를 쓴다. 주문이 `CANCELLED`가 된 뒤 다시 사면 **새 키**를 만든다. 같은 키를 쓰면 취소된 주문만 계속 돌아온다.
- **실시간 재동기화 엔드포인트 (`ADR-0010`):** WebSocket 재연결 또는 `RESYNC_REQUIRED` 수신 시 클라이언트는 `GET /api/broadcasts/{broadcastId}/sync`로 최근 채팅·현재 상품·딜 잔여 수량·활성 주의/정정 알림을 일괄 복구한다.
  - 비로그인도 호출할 수 있다. 아래 두 항목은 서버가 세션으로 본인을 확인해 해당자에게만 담는다. 요청 값으로 사용자를 지정받지 않는다.
  - `purchasedProductIds`: 로그인한 본인이 이 방송에서 산(`PAID`) 상품 ID 목록. 놓친 `PURCHASE_CONFIRMED`를 복구한다. 비로그인이면 빈 배열이다.
  - `hostWarnings`: **그 방송의 진행자에게만** 주는 활성 `HOST_WARNING` 목록. 다른 사용자의 응답에는 이 필드를 넣지 않는다.
  - 사용자마다 내용이 다르므로 `Cache-Control: no-store`로 응답한다.
- **v1 확장:** 회원·상품·주문·외주 마켓·운영 관제별 상세 REST 엔드포인트는 각 기능 구현 PR에서 `docs/api/`에 추가한다.

---

## 6. 합의가 필요한 점

v0로 병렬 개발을 시작하되, 아래는 해당 기능을 구현하기 전에 정한다.

| 항목 | 왜 필요한가 | 제안 | 합의할 사람 |
|---|---|---|---|
| `/stt-ws` 인증 | `ai-engine`은 DB와 로그인 세션을 해석하지 않는데, `ADR-0007`은 로그인·방송 권한 확인을 요구한다. 없으면 아무나 남의 방송에 음성을 보낼 수 있다 | `backend`가 방송 진행자에게 60초짜리 1회용 티켓을 발급해 Redis에 두고, `ai-engine`이 연결 때 확인하고 지운다 | 민구 · 국환 · 도영 |
| `/internal/**` 호출 확인 | ALB 규칙이 잘못 바뀌면 내부 API가 외부에 열린다. ALB도 VPC 안에서 요청을 넘기므로 IP 대역만으로는 외부 요청을 확실히 구분하기 어렵다 | 보안그룹에 더해 Spring Security가 내부 토큰 헤더를 확인한다. `ai-engine`은 `BACKEND_INTERNAL_URL`(MVP는 EC2 `#1` 사설 IP)로 호출하고, 백엔드가 2대가 되면 주소 전환 방법을 정한다 | 민기 · 우진 · 도영 |
| `criterionIds` → `violationTypes` 대응 | 현재 코드의 기준 7개는 6종 유형과 아직 연결되지 않았다(`ai-engine/README.md`) | 대응표를 `criteria.json`에 둔다 | 도영 |
| 나머지 STOMP 이벤트의 `data` 필드 | `VIEWER_ALERT` 외에는 필드가 정해지지 않았다 | 각 기능 구현 PR에서 이 문서에 추가한다. `HOST_WARNING`부터 정한다 | 민구 · 각 기능 담당 |
