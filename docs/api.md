# API 명세서
상태: 초안

프론트, 백엔드, AI 엔진이 주고받는 주소와 형식을 적은 문서다. 서로 다른 사람이 만드는 앱이 여기 적힌 모양만 믿고 붙는다. 형식을 바꾸는 PR은 이 문서도 함께 고치고, 상대 앱 담당자의 확인을 받는다.

## 목차
1. 지금 있는 주소
2. 공통 규칙
3. 로그인과 회원
4. 방송
5. 상품과 주문
6. 실시간 소식
7. AI 엔진
8. 적는 법

## 1. 지금 있는 주소

| 주소 | 앱 | 답 | 쓰는 곳 |
|---|---|---|---|
| `GET /health` | 프론트 서버 | `ok` | 로드밸런서, 배포 확인 |
| `GET /api/health` | 백엔드 | `{"status":"ok","service":"backend"}` | 로드밸런서, 배포 확인 |
| `GET /stt-health` | AI 엔진 | `{"status":"ok","service":"ai-engine"}` | 로드밸런서, 배포 확인 |

## 2. 공통 규칙

**답의 모양.** 성공하면 `data`에, 실패하면 `error`에 담는다. 두 칸 가운데 하나는 늘 `null`이다. 아래 3장부터는 `data`와 `error` 안에 들어가는 것만 적는다.

```json
{"success": true, "data": {"orderId": 31}, "error": null}
{"success": false, "data": null, "error": {"code": "OUT_OF_STOCK", "message": "재고가 부족합니다."}}
```

화면은 `code`를 보고 무엇을 할지 정한다. `message`는 사람이 읽는 글이라 언제든 바뀔 수 있다.

| 상태 번호 | `code` | 화면이 할 일 |
|---|---|---|
| 400 | `VALIDATION_ERROR` | 잘못 쓴 곳을 알려 준다 |
| 401 | `UNAUTHORIZED` | 로그인 화면으로 보낸다 |
| 403 | `FORBIDDEN` | 권한이 없다고 알린다 |
| 404 | `NOT_FOUND` | 없는 화면이라고 알린다. 남의 것을 열어도 이 답이 온다 |
| 409 | `OUT_OF_STOCK`, `PRICE_CHANGED`, `INVALID_STATE`, `IDEMPOTENCY_KEY_REUSED` | 그사이 바뀐 것을 다시 읽어 보여 준다 |
| 500 | `INTERNAL_ERROR` | 잠시 뒤 다시 하라고 알린다 |
| 503 | `RETRY_LATER` | 사람이 몰렸다고 알리고 잠시 뒤 다시 한다. 아직 보내는 곳은 없다 |

**로그인한 사람.** 브라우저가 `SESSION` 쿠키를 저절로 보낸다. 바꾸는 요청(`POST`, `PATCH`, `DELETE`)에는 `XSRF-TOKEN` 쿠키의 값을 `X-XSRF-TOKEN` 헤더로 함께 보낸다. 다른 사이트가 우리 회원인 척 요청하는 것을 막는 장치다.

**시각과 돈.** 시각은 UTC로 적은 글자다(`2026-12-26T11:05:02Z`). 화면이 한국 시각으로 바꿔 보여 준다. 방송을 시작한 뒤 지난 시간은 `offsetMs`에 밀리초로 적는다(3분 20초는 `200000`). 돈은 원 단위 정수다.

**같은 요청이 두 번 왔을 때.** 주문은 `Idempotency-Key` 헤더, 채팅은 `clientId`에 화면이 만든 번호(UUID)를 넣는다. 답을 못 받아 다시 보낼 때는 같은 번호를 쓴다. 그러면 서버는 새로 만들지 않고 처음의 답을 준다. 다른 내용을 보낼 때는 새 번호를 만든다. 같은 번호로 다른 내용이 오면 409 `IDEMPOTENCY_KEY_REUSED`다.

## 3. 로그인과 회원

민기의 예전 코드([#133](https://github.com/pinn99k/final_jungle/pull/133))를 그대로 가져왔다. 고른 이유는 민기가 adr.md에 적는다.

### POST /api/auth/login : 로그인 (R-002)
- 누가: 누구나
- 보내는 것: `email`, `password`. 이 요청만 JSON이 아니라 폼 형식이다
- 성공: 200 `{"id": 8, "email": "buyer@tcomuse.test", "nickname": "지민", "role": "BUYER"}`
- 실패: 401 `UNAUTHORIZED`. 이메일과 비밀번호 가운데 무엇이 틀렸는지는 알려 주지 않는다

### POST /api/auth/logout : 로그아웃 (R-002)
- 성공: 200 `null`

### GET /api/auth/me : 내 정보 (R-002)
- 누가: 로그인한 사람
- 성공: 200 로그인과 같은 답
- 실패: 401 `UNAUTHORIZED`

## 4. 방송

### GET /api/broadcasts : 방송 중인 방송 목록 (R-105)
- 누가: 누구나
- 성공: 200 `[{"id": 1, "title": "겨울 방송", "hostNickname": "수아", "startedAt": "2026-12-26T11:00:00Z", "product": {"name": "패딩", "imageUrl": "...", "price": 90000}}]`
- 시작 전이거나 끝난 방송은 나오지 않는다. 최근에 켠 방송이 앞에 온다
- `product`는 지금 소개하는 상품이다. 아직 없으면 목록의 첫 상품이다

### GET /api/broadcasts/mine : 내가 맡은 방송 목록 (R-601, R-702)
- 누가: 쇼호스트와 기업. 쇼호스트는 자기가 진행하는 방송, 기업은 자기가 맡긴 방송이 나온다
- 성공: 200 `[{"id": 1, "title": "겨울 방송", "status": "SCHEDULED", "scheduledAt": "2026-12-26T11:00:00Z", "startedAt": null}]`. 시작 전과 끝난 방송도 나온다

### GET /api/broadcasts/{id} : 방송 화면 열기 (R-703, R-705)
- 누가: 누구나. 끝난 방송과 시작 전인 방송도 열린다
- 성공: 200
```json
{
  "id": 1, "title": "겨울 방송", "status": "LIVE", "hostNickname": "수아",
  "startedAt": "2026-12-26T11:00:00Z", "endedAt": null, "endReason": null,
  "current": {"productId": 2, "eventId": 57, "offsetMs": 200000},
  "products": [
    {"id": 2, "name": "패딩", "imageUrl": "...", "price": 90000,
     "options": [{"id": 2, "color": null, "size": null, "stock": 5}]}
  ]
}
```
- `current`는 아직 소개한 상품이 없으면 `null`이다
- 색과 크기를 만들기 전에는 `options`가 늘 하나이고 `color`와 `size`가 `null`이다. 화면은 하나뿐이면 고르는 칸을 보이지 않는다
- 실패: 404 `NOT_FOUND`

### POST /api/broadcasts/{id}/entries : 들어왔다고 남기기 (R-001)
- 누가: 누구나
- 보내는 것: `{"visitorId": "<UUID>"}`. 브라우저가 처음 한 번 만들어 계속 쓴다
- 성공: 200 `null`. 같은 번호로 다시 와도 한 번만 센다
- 실패: 409 `INVALID_STATE` 방송 중이 아닐 때

### POST /api/broadcasts/{id}/start : 방송 켜기 (R-702)
- 누가: 이 방송을 맡은 쇼호스트
- 성공: 200 `{"status": "LIVE", "startedAt": "..."}`. 이미 켜져 있으면 처음 켠 때를 준다
- 실패: 404 맡지 않은 방송, 409 `INVALID_STATE` 끝난 방송

### POST /api/broadcasts/{id}/current-product : 소개하는 상품 바꾸기 (R-304, R-004)
- 누가: 이 방송을 맡은 쇼호스트
- 보내는 것: `{"productId": 2}`
- 성공: 200 `{"productId": 2, "eventId": 57, "offsetMs": 200000}`. 이미 소개하는 상품이면 새로 남기지 않는다
- 실패: 404 맡지 않은 방송이거나 이 방송에 없는 상품, 409 `INVALID_STATE` 방송 중이 아닐 때

### POST /api/broadcasts/{id}/end : 방송 끝내기 (R-702)
- 누가: 이 방송을 맡은 쇼호스트
- 성공: 200 `{"status": "ENDED", "endedAt": "...", "endReason": "HOST"}`. 이미 끝났으면 처음 끝난 때를 준다
- 실패: 404 맡지 않은 방송, 409 `INVALID_STATE` 켠 적 없는 방송

### GET /api/broadcasts/{id}/chats : 채팅 읽기 (R-704)
- 누가: 누구나
- 보내는 것: `?afterId=120`이면 이 글보다 뒤의 글만. 없으면 처음부터 센다
- 한 번에 최근 50개까지 온다. 끊긴 사이에 50개가 넘게 쌓였으면 오래된 것은 오지 않는다
- 성공: 200 `[{"id": 121, "clientId": "<UUID>", "nickname": "지민", "body": "세탁기 돌려도 돼요?", "offsetMs": 240000}]`. 오래된 글이 앞에 온다
- 쓰는 것은 웹소켓으로 한다(6장)

### GET /api/broadcasts/{id}/report : 리포트 숫자 보기 (R-601, R-603)
- 누가: 이 방송의 기업과 쇼호스트, 운영자
- 성공: 200 `{"visitorCount": 1, "orderCount": 1, "salesAmount": 90000, "endReason": "HOST"}`
- 실패: 404 자기 방송이 아닐 때

## 5. 상품과 주문

### POST /api/orders : 주문하기 (R-803, R-805, R-808)
- 누가: 로그인한 소비자
- 헤더: `Idempotency-Key: <UUID>`. '구매'를 누를 때 하나 만든다
- 보내는 것: `{"broadcastId": 1, "items": [{"optionId": 2, "quantity": 1, "unitPrice": 90000}]}`. `unitPrice`는 화면에서 본 가격이고, 낼 돈은 서버가 계산한다
- 성공: 201 `{"orderId": 31, "totalAmount": 90000, "orderedAt": "..."}`
- 실패: 409 `OUT_OF_STOCK` 재고가 모자랄 때, 409 `PRICE_CHANGED` 본 가격과 지금 가격이 다를 때, 409 `IDEMPOTENCY_KEY_REUSED` 같은 번호로 다른 것을 살 때, 409 `INVALID_STATE` 켜지 않은 방송일 때, 404 없는 옵션이거나 이 방송에 없는 상품, 400 수량이 1~99가 아니거나 같은 옵션을 두 번 담았을 때
- 한 번에 20가지까지 담는다. 하나라도 재고가 모자라면 아무것도 사지지 않는다
- `broadcastId`가 `null`이면 방송과 상관없이 산 주문이다
- 두 번 눌렀을 때: 주문은 하나만 생기고 같은 답이 온다
- 방송이 방금 끝났어도 살 수 있다 (R-504). 언제까지 받을지는 방송 끝내기를 만들 때 정한다

## 6. 실시간 소식

서버가 먼저 화면으로 보내는 것(채팅, 안내, 경고)을 적는다. 화면은 방송에 들어올 때 `/ws`에 웹소켓을 하나 잇고, 나가면 끊는다. 웹소켓은 한 번 이어 두면 서버와 화면이 아무 때나 서로 보낼 수 있는 통로다. 그 위에서 주소를 나눠 쓰는 약속으로 STOMP를 쓴다.

| 주소 | 방향 | 누가 | 오가는 것 |
|---|---|---|---|
| `/sub/broadcasts/{id}` | 서버에서 화면으로 | 누구나 | 그 방송을 보는 모두에게 가는 소식 |
| `/user/queue/notices` | 서버에서 화면으로 | 로그인한 본인 | 한 사람에게만 가는 소식 |
| `/pub/broadcasts/{id}/chat` | 화면에서 서버로 | 로그인한 사람 | 채팅 쓰기 |

연결할 때(`CONNECT`)도 `X-XSRF-TOKEN` 헤더를 함께 보낸다. 이 표에 없는 주소는 모두 막고, 요청한 사람의 연결만 끊는다. 로그인이 풀리면 그 로그인으로 이은 연결도 끊고, 화면은 로그인하지 않은 상태로 다시 잇는다.

소식은 모두 같은 모양이다.

```json
{"type": "PRODUCT_CHANGED", "broadcastId": 1, "data": {"productId": 2, "eventId": 57, "offsetMs": 200000}}
```

| `type` | 언제 | 누구에게 | `data` |
|---|---|---|---|
| `PRODUCT_CHANGED` | 소개하는 상품이 바뀌었다 | 모두 | 4장의 `current`와 같다 |
| `CHAT_MESSAGE` | 새 글이 올라왔다 | 모두 | 4장의 채팅 하나와 같다 |
| `BROADCAST_ENDED` | 방송이 끝났다 | 모두 | `{"endedAt": "...", "endReason": "HOST"}` |
| `CHAT_REJECTED` | 내 글이 올라가지 않았다 | 본인 | `{"clientId": "<UUID>", "code": "INVALID_STATE"}` |

### /pub/broadcasts/{id}/chat : 채팅 쓰기 (R-704)
- 보내는 것: `{"clientId": "<UUID>", "body": "세탁기 돌려도 돼요?"}`. 200자까지
- 성공: 모두에게 `CHAT_MESSAGE`가 간다. 쓴 사람은 `clientId`를 보고 자기 글이 올라간 것을 안다
- 실패: 쓴 사람에게 `CHAT_REJECTED`가 간다. 빈 글이거나 200자를 넘으면 `VALIDATION_ERROR`, 방송 중이 아니면 `INVALID_STATE`, 다른 방송에 쓴 글의 번호를 다시 쓰면 `IDEMPOTENCY_KEY_REUSED`
- 두 번 보냈을 때: 글은 하나만 남고, `CHAT_MESSAGE`는 한 번 더 간다. 화면은 이미 있는 `id`를 버린다

### 놓치지 않는 법
- **저장이 먼저, 보내기는 그다음이다.** DB에 저장한 뒤에 소식을 보낸다. 거꾸로 하면 저장하지 못한 글이 화면에만 보인다.
- **듣기가 먼저, 읽기는 그다음이다.** 화면은 `/sub/broadcasts/{id}`를 듣기 시작한 뒤에 4장의 방송과 채팅을 읽는다. 거꾸로 하면 그 사이에 온 소식을 놓친다. 듣겠다고 할 때 `receipt` 헤더에 아무 글자나 넣으면, 서버가 듣기를 시작한 뒤 같은 글자로 `RECEIPT`를 보낸다. 이것을 받은 뒤에 읽는다.
- **끊겼다가 이어지면** 그사이 소식은 다시 오지 않는다. 처음처럼 듣고 나서 다시 읽는다. 채팅은 `?afterId=`로 놓친 것만 읽는다.
- **늦게 오거나 두 번 온 소식은 버린다.** 가지고 있는 `eventId`보다 작거나 같은 `PRODUCT_CHANGED`와, 이미 있는 `id`의 채팅이 그렇다 (R-004).

## 7. AI 엔진

백엔드와 AI 엔진이 주고받는 것을 적는다.

## 8. 적는 법

위 3~7장의 알맞은 곳에 API 하나를 한 절로 더한다. 맨 끝에 몰아 적으면 여러 PR이 같은 줄에서 부딪힌다.

```text
### POST /api/orders : 주문하기 (R-12)
- 누가: 로그인한 구매자
- 보내는 것: {"productId": 7, "quantity": 1}
- 성공: 201 {"orderId": 31}
- 실패: 409 OUT_OF_STOCK 재고가 없을 때
- 두 번 눌렀을 때: 주문은 하나만 생기고 같은 답이 온다
```
