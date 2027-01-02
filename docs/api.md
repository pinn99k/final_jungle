# API 명세서
상태: 초안

프론트, 백엔드, AI 엔진이 주고받는 주소와 형식을 적은 문서다. 서로 다른 사람이 만드는 앱이 여기 적힌 모양만 믿고 붙는다. 형식을 바꾸는 PR은 이 문서도 함께 고치고, 상대 앱 담당자의 확인을 받는다.

제목 끝의 `됨`은 지금 부를 수 있는 것이고, `초안`은 아직 없는 것이다. 초안은 그 플로우를 잡은 사람이 만들면서 고친다. 다른 플로우가 이미 쓰고 있는 모양을 바꿀 때만 그 사람에게 먼저 알린다. 플로우 번호는 [이슈 #127](https://github.com/pinn99k/final_jungle/issues/127)의 번호다.

## 목차
1. 지금 있는 주소
2. 공통 규칙
3. 로그인과 회원
4. 방송
5. 상품, 찾기, 주문
6. 실시간 소식
7. AI 엔진
8. 적는 법

## 1. 지금 있는 주소

| 주소 | 앱 | 답 | 쓰는 곳 |
|---|---|---|---|
| `GET /health` | 프론트 서버 | `ok` | 로드밸런서, 배포 확인 |
| `GET /api/health` | 백엔드 | `{"status":"ok","service":"backend"}` | 로드밸런서, 배포 확인 |
| `GET /stt-health` | AI 엔진 | `{"status":"ok","service":"ai-engine"}` | 로드밸런서, 배포 확인 |
| `POST /api/auth/signup` | 백엔드 | 3장 | 가입 화면 |
| `POST /api/auth/guest` | 백엔드 | 3장 | 방송 화면의 시작 창 |
| `POST /api/auth/login`, `POST /api/auth/logout` | 백엔드 | 3장 | 로그인 화면, 모든 화면 위쪽의 로그아웃 버튼 |
| `GET /api/auth/me` | 백엔드 | 3장 | 모든 화면 |
| `PUT /api/auth/me/nickname`, `PUT /api/auth/me/password` | 백엔드 | 3장 | 내 정보 화면 |
| `GET`, `POST`, `PUT`, `DELETE /api/auth/me/optional-info` | 백엔드 | 3장 | 내 정보 화면 |
| `POST /api/auth/me/withdrawal` | 백엔드 | 3장 | 내 정보 화면 |
| `GET /api/broadcasts` | 백엔드 | 4장 | 첫 화면 |
| `GET /api/broadcasts/replays` | 백엔드 | 4장 | 홈, 상품 상세 |
| `GET`, `PUT /api/showhosts/me`, `GET /api/showhosts`, `GET /api/showhosts/{id}` | 백엔드 | 4장 | 내 소개 관리, 쇼호스트 찾기와 상세 |
| `GET /api/profiles/{id}` | 백엔드 | 4장 | 판매자와 쇼호스트 공개 프로필 |
| `GET /api/broadcasts/{id}` | 백엔드 | 4장 | 방송 화면, 방송 진행 화면, 방송 리포트 |
| `GET /api/broadcasts/{id}/share` | 백엔드 | 4장 | 방송 공유 미리보기와 시청 화면 이동 |
| `GET /api/broadcasts/{id}/timeline` | 백엔드 | 4장 | 시청자용 목차 |
| `GET`, `POST /api/broadcasts/{id}/timeline/settings` | 백엔드 | 4장 | 진행자의 분석 설정 |
| `GET`, `POST`, `DELETE /api/admin/timeline/key`, `POST /api/admin/timeline/{id}/captions` | 백엔드 | 4장 | 운영자의 키 관리와 자막 조회 |
| `GET /api/broadcasts/{id}/scenes/full` | 백엔드 | 4장 | 방송 시각을 다시보기 위치로 변환 |
| `GET /api/broadcasts/{id}/scenes/full/playlist.m3u8` | 백엔드 | 4장 | 종료 방송 전체 다시보기 |
| `GET /api/broadcasts/{id}/scenes/{productId}`, 뒤에 `/playlist.m3u8`을 붙인 주소 | 백엔드 | 4장 | 방송 화면의 설명 장면 보기 |
| `GET /api/broadcasts/{id}/report` | 백엔드 | 4장 | 방송 리포트 |
| `GET`, `POST /api/broadcasts/{id}/review` | 백엔드 | 4장 | 방송 리포트의 평가 |
| `GET /api/broadcasts/{id}/live-metrics` | 백엔드 | 4장 | 방송 진행 |
| `GET /api/broadcasts/comparison` | 백엔드 | 4장 | 방송 성과 비교 |
| `POST /api/broadcasts/{id}/entries` | 백엔드 | 4장 | 시청 시작·유지·퇴장 |
| `POST /api/broadcasts/{id}/clicks` | 백엔드 | 4장 | 방송 화면의 상품 누름과 설명 장면 보기 |
| `GET /api/broadcasts/{id}/host-sounds/{key}` (초안) | 백엔드 | 소리 그대로. 4장 | AI 방송의 방송 화면 |
| `GET /api/broadcasts/{id}/chats` | 백엔드 | 4장 | 방송 화면과 방송 진행 화면의 채팅 |
| `GET`, `PUT`, `DELETE /api/broadcasts/{id}/like` | 백엔드 | 4장 | 방송 화면의 좋아요 |
| `DELETE /api/broadcasts/{id}/replay` | 백엔드 | 4장 | 내 방송, 운영 화면 |
| `GET /api/broadcasts/mine` | 백엔드 | 4장 | 내 방송, 방송 진행 화면, 로그아웃 버튼 |
| `POST /api/broadcasts`, `GET /api/broadcasts/hosts` | 백엔드 | 4장 | 방송 만들기 화면 |
| `GET /api/ai-broadcasts/availability`, `POST /api/ai-broadcasts`, `GET /api/ai-broadcasts/{id}`, `DELETE /api/ai-broadcasts/{id}`, 뒤에 `/answers`, `/stories/{storyId}`, `/retry`, `/approval`, `/test-events`를 붙인 `POST` (초안) | 백엔드 | 4장 | AI에게 맡기기, 물어볼 것, 대본 확인 화면, 방송 화면의 시험 칸 |
| `POST /api/broadcasts/{id}/ingest`, `/start`, `/end`, `/current-product`, `/current-product/end`, `/notice` | 백엔드 | 4장 | 방송 진행 화면. `/end`는 로그아웃 버튼도 쓴다 |
| `GET /api/admin/broadcasts/ended`, `/speech-warnings`, `POST /api/admin/broadcasts/{id}/end`, `PUT /api/admin/broadcasts/{id}/replay-visibility` | 백엔드 | 4장 | 운영 화면 |
| `GET /api/broadcasts/{id}/speech-warnings`, `POST /api/broadcasts/{id}/speech-warnings/release` | 백엔드 | 4장 | 방송 진행 화면 |
| `GET`, `POST /api/recruitments`, `GET /api/recruitments/mine`, `GET /api/recruitments/{id}`, `POST /api/recruitments/{id}/close` | 백엔드 | 4장 | 모집 글 화면 |
| `GET`, `POST /api/recruitments/{id}/applications`, `GET /api/recruitments/applied` | 백엔드 | 4장 | 모집 글 화면의 지원 |
| `GET /api/notifications`, `GET /api/notifications/unread-count`, `POST /api/notifications/read` | 백엔드 | 3장 | 알림 화면. 안 읽은 수는 로그인한 모든 화면의 상단 바 |
| `GET /api/products`, `GET /api/products/{id}` | 백엔드 | 5장 | 첫 화면과 카테고리 화면의 상품 목록, 상품 상세 화면 |
| `GET /api/product-qa`, `POST /api/products/{id}/questions` | 백엔드 | 5장 | 상품 상세와 방송 시청 화면의 개인 질문 |
| `GET /api/products/kinds` | 백엔드 | 5장 | 상단 바의 카테고리 판, 첫 화면의 인기 상품, 카테고리 화면 |
| `POST /api/products`, `GET /api/products/mine` | 백엔드 | 5장 | 상품 화면, 방송 만들기 화면 |
| `GET`, `PATCH /api/products/mine/{id}` | 백엔드 | 5장 | 상품 화면의 가격과 재고 창 |
| `GET /api/products/mine/submissions` | 백엔드 | [5장](#상품-검수-403) | 기업의 검수 결과 |
| `GET /api/admin/product-submissions`, `GET /api/admin/product-submissions/history`, `GET·POST /api/admin/product-submissions/{id}/actions`, `GET /api/admin/product-submissions/{id}/product`, `GET /api/admin/product-submissions/{id}/product/images/{index}`, `GET /api/admin/product-submissions/{id}/images/{index}`, `POST /api/admin/product-submissions/{id}` | 백엔드 | [5장](#상품-검수-403) | 운영자의 상품 검수 |
| `POST /internal/product-screening` | AI 엔진 | [5장](#상품-검수-403) | 백엔드의 자동 검수 요청 |
| `GET /api/products/images/{id}` | 백엔드 | 사진 또는 3D 파일 그대로. 5장 | 상품 사진과 3D가 나오는 화면 |
| `POST /api/products/model-preview` | 백엔드 | 5장 | 기업의 상품 등록과 AI 방송 준비 |
| `PUT /api/products/{id}/model` | 백엔드 | 5장 | 기업이 확인한 상품 3D 최초 연결 |
| `POST /api/products/presenter-voice` | 백엔드 | 5장 | 기업의 AI 방송 미리보기 |
| `GET /api/products/choices`, `GET /api/products/form`, `POST /api/products/tag-suggestions` | 백엔드 | 5장 | 상품 올리기 화면 |
| `GET /api/search`, `POST /api/search/{id}/choice` | 백엔드 | 5장 | 첫 화면의 찾기 |
| `GET /api/cart`, `POST /api/cart`, `PUT /api/cart/{optionId}`, `DELETE /api/cart/{optionId}` | 백엔드 | 5장 | 장바구니 화면, 상단 바, 상품 상세 화면, 방송 화면의 상품 자리 |
| `GET`, `POST /api/addresses`, `PUT`, `DELETE /api/addresses/{id}`, `PUT /api/addresses/{id}/default` | 백엔드 | 5장 | 내 정보 화면, 주문서, 방송 화면의 구매 창 |
| `GET /api/wishes`, `GET /api/wishes/ids`, `PUT /api/wishes/{productId}`, `DELETE /api/wishes/{productId}` | 백엔드 | 5장 | 찜한 상품 화면, 상품 카드, 상품 상세 화면 |
| `/api/products/{productId}/inquiries`, `/api/inquiries`, `/api/seller/inquiries` | 백엔드 | [5장](#구매-전-상품-문의-354-374) | 구매 전 상품 문의와 답변 |
| `/api/products/{productId}/qas`, `/api/seller/inquiries/{id}/qa`, `/api/seller/products/{productId}/qas/{id}` | 백엔드 | 5장 | 공식 상품 Q&A |
| `/api/seller/inquiries/voice`, `/api/seller/inquiries/{id}/voice` | 백엔드 | [5장](#판매자-음성-초안-486) | 판매자 답변 초안 |
| `POST /api/orders` | 백엔드 | 5장 | 방송 화면의 구매 창, 주문서 |
| `POST /api/payments/{id}/confirm`, `/abandon` | 백엔드 | 5장 | 구매 창, 장바구니 화면, 결제에서 돌아온 화면 |
| `GET /api/orders` | 백엔드 | 5장 | 내 주문 화면 |
| `GET`, `POST /api/orders/{id}/inquiries/{companyId}`, `GET /api/seller/order-inquiries` | 백엔드 | 5장 | 내 주문과 기업 주문함의 주문 문의 |
| `GET /api/orders/{id}` | 백엔드 | 5장 | 아직 없음 |
| `POST /api/orders/{id}/cancel` | 백엔드 | 5장 | 내 주문 화면 |
| `GET`, `POST /api/admin/speech-settings` | 백엔드 | 4장 | 방송 운영 |
| `POST /api/broadcasts/{id}/speech-ticket`, `GET /api/broadcasts/{id}/speech-listening` | 백엔드 | 4장 | 방송 진행 화면 |
| `/stt-ws` | AI 엔진 | 7장 | 방송 진행 화면 |
| `POST /internal/product-qa` | AI 엔진 | 7장 | 백엔드만 부른다 |
| `POST /internal/timeline` | AI 엔진 | 7장 | 백엔드만 부른다 |
| `POST /internal/speech/check`, `POST /internal/speech/lines` | 백엔드 | 7장 | AI 엔진만 부른다. 로드밸런서에 길이 없다 |
| `POST /product-models` | AI 엔진 | 7장 | 백엔드가 3D 미리보기를 요청한다 |
| `POST /presenter-voice` | AI 엔진 | 7장 | 백엔드가 대사 한 줄의 음성을 요청한다 |
| `POST /scripts/questions`, `POST /scripts` (초안) | AI 엔진 | 7장 | 백엔드만 부른다. 로드밸런서에 길이 없다 |
| `PUT`, `DELETE /host/{id}`, `POST /host/{id}/beat`, `GET /host/sounds/{key}` (초안) | AI 엔진 | 7장 | 백엔드만 부른다. 로드밸런서에 길이 없다 |
| `/ws` | 백엔드 | 6장 | 방송 화면, 방송 진행 화면 |
| `GET /api/dev/demo` | 백엔드 | `{"broadcastId": 1}` | 시연 방송. 내 컴퓨터에서만 열린다. 지웠으면 404 `NOT_FOUND` |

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
| 400 | `PROFANITY` | 채팅은 입력칸을 비우고 부적절한 단어가 있어 올리지 않았다고 알린다. 라이브 AI 공개 전달과 판매자 답변도 같은 금칙어를 검사하고 수정할 수 있게 한다 |
| 429 | `CHAT_TOO_FAST`, `CHAT_REPEATED` | 너무 많이 썼는지, 같은 말을 되풀이했는지와 남은 시간을 보여 주고 그동안 보내지 못하게 한다. 채팅에서만 난다 |
| 429 | `TOO_MANY_ATTEMPTS` | 로그인, 가입, 가입 없이 시작하기에서는 `message`에 적힌 남은 시간을 보여 준다. 상품 질문에서는 재시도 안내를 보여 준다 |
| 403 | `CHAT_BANNED` | 쓰는 칸을 닫고, 도배가 이어져 이 방송에서는 쓸 수 없다고 알린다. 채팅에서만 난다 |
| 409 | `INVALID_STATE` | 그사이 바뀐 것을 다시 읽어 보여 준다 |
| 409 | `GUEST_EXPIRED` | 새로 고치지 않고 `message`를 보여 준다. 가입 없이 시작하기에서만 난다 |
| 409 | `NOT_INTRODUCED` | '아직 소개 전'이라고 알린다 |
| 409 | `SCENE_NOT_READY` | '잠시 뒤에 볼 수 있어요'라고 알린다 |
| 409 | `IDEMPOTENCY_KEY_REUSED` | 새 번호로 다시 보낸다 |
| 503 | `VIDEO_UNAVAILABLE` | 영상을 준비하지 못했다고 알리고 다시 누르게 한다 |
| 503 | `PRODUCT_QA_UNAVAILABLE` | 지금 답할 수 없는 이유와 재시도 안내를 질문 자리에 보여 준다 |
| 503 | `IMAGE_UNAVAILABLE` | 사진을 저장하지 못했다고 알리고 다시 누르게 한다 |
| 503 | `MODEL_UNAVAILABLE` | 3D를 만들 수 없다고 알리고 다시 시도하거나 사진만으로 올리게 한다 |
| 503 | `VOICE_UNAVAILABLE` | 진행자 음성을 준비하지 못했다고 알리고 다시 시도하게 한다 |
| 503 | `CLICK_UNAVAILABLE` | 아무것도 하지 않는다. 손님에게 알리지 않는다 |
| 500 | `INTERNAL_ERROR` | 잠시 뒤 다시 하라고 알린다 |

한 기능에서만 나는 실패(품절 같은 것)는 그 주소의 '실패'에 적고, 만들 때 `ErrorCode`에 더한다.

**누가 요청했나.** 화면은 자기가 누구인지 적어 보내지 않는다. 브라우저가 저절로 보내는 쿠키를 보고 서버가 알아낸다. 요청에 적힌 회원 번호는 누구나 바꿔 보낼 수 있어서다.

**시각과 돈.** 시각은 UTC로 적은 글자다(`2026-12-26T11:05:02Z`). 화면이 한국 시각으로 바꿔 보여 준다. 방송을 시작한 뒤 지난 시간은 `offsetMs`에 밀리초로 적는다(3분 20초는 `200000`). 돈은 원 단위 정수다.

**같은 요청이 두 번 왔을 때.** 주문, 상품 올리기, 가격과 재고 바꾸기, 모집 글 올리기는 `Idempotency-Key` 헤더, 채팅은 `clientId`에 화면이 만든 번호(UUID)를 넣는다. 답을 못 받아 다시 보낼 때는 같은 번호를 쓴다. 그러면 서버는 새로 만들지 않고 처음의 답을 준다. 다른 내용을 보낼 때는 새 번호를 만든다. 같은 번호로 다른 내용이 오면 409 `IDEMPOTENCY_KEY_REUSED`다.

## 3. 로그인과 회원

이렇게 정한 이유는 [adr.md](adr.md)의 #95에 있다.

로그인하면 브라우저가 `SESSION` 쿠키를 저절로 보낸다. 바꾸는 요청(`POST`, `PUT`, `PATCH`, `DELETE`)과 웹소켓 연결에는 `XSRF-TOKEN` 쿠키의 값을 `X-XSRF-TOKEN` 헤더로 함께 보낸다. 다른 사이트가 우리 회원인 척 요청하는 것을 막는 장치다.

- 이 토큰은 로그인과 로그아웃 때 바뀐다. 변수에 담아 두지 말고 보낼 때마다 쿠키에서 읽는다.
- 쿠키가 아직 없으면 조회(`GET`)를 하나 먼저 보낸다. 부를 조회가 없으면 `GET /api/auth/me`를 부른다. 401이어도 쿠키는 내려온다. 쿠키가 없는 채로 여러 요청을 함께 보내면 답마다 다른 토큰이 오고 마지막 것만 남으므로, 하나만 먼저 보낸다. 화면에서는 `src/api/client.ts`가 한다.
- 웹소켓은 이을 때(STOMP `CONNECT`) 같은 헤더를 넣는다. 로그인하지 않은 사람도 넣는다. 이때 온 `FORBIDDEN`은 토큰이 없거나 그사이 바뀐 것이므로 토큰을 새로 읽어 다시 잇는다. 이어진 뒤에 온 `FORBIDDEN`은 막힌 주소를 부른 것이라 다시 잇지 않는다.
- 봉투가 아닌 답도 올 수 있다. Redis가 멈췄을 때의 500은 HTML이고, 주소 모양이 잘못됐을 때의 400은 Spring의 기본 오류 JSON(`{"timestamp": ..., "error": "Bad Request"}`)이다. 봉투 모양이 아니면 실패로 다룬다.

### POST /api/auth/signup : 이메일로 가입 (R-007) · 됨
- 누가: 누구나
- 보내는 것: `{"email": "name@example.com", "password": "...", "nickname": "지민", "termsVersion": "2027-01-01", "over14": true}`. 이메일은 254자, 닉네임은 30자까지다. 닉네임에는 완성된 한글, 영문, 숫자, `_`, `.`, `-`와 한 칸짜리 빈칸만 쓴다. 비밀번호는 8자 이상, 72바이트 이하(한글은 한 글자가 3바이트)다
- `termsVersion`은 화면에 보인 이용약관의 버전이고 `over14`는 만 14세 이상이라고 확인한 것이다. 둘 중 하나라도 없거나 버전이 지금 것이 아니면 400 `VALIDATION_ERROR`다(R-022)
- 성공: 201 `null`. 가입만 되고 로그인은 되지 않는다. 화면은 로그인 화면으로 보낸다
- 가입한 사람은 모두 소비자다. `role`을 적어 보내도 쓰지 않는다
- 선택 정보에 동의한 사람은 `optionalInfo`도 보낸다. 모양은 아래 `POST /api/auth/me/optional-info`와 같다. 동의하지 않았으면 빼거나 `null`로 보낸다. 이 안의 값이 틀리면 400이고 회원도 생기지 않는다
- 실패: 400 `VALIDATION_ERROR` 비었거나 맞지 않을 때, 409 `EMAIL_TAKEN` 이미 가입한 이메일일 때. 409 `NICKNAME_TAKEN` 이미 쓰는 닉네임일 때. 둘 다 대소문자만 다른 것도 같은 것으로 본다
- 한 IP에서 10분에 30번까지만 가입한다. 넘으면 429 `TOO_MANY_ATTEMPTS`이고, 처음 가입한 때부터 10분이 지나면 풀린다. 실패한 가입은 세지 않는다. 횟수는 서버 설정 `SIGNUP_LIMIT_PER_IP`로 바꾼다
- 409를 보면 그 이메일이 가입돼 있는지 알 수 있다. 로그인은 이것을 숨기지만, 가입은 확인 메일을 보내지 않는 한 알려 줄 수밖에 없다

### POST /api/auth/guest : 가입 없이 시작하기 (R-008) · 됨
- 누가: 로그인하지 않은 사람
- 보내는 것: `{"termsVersion": "2027-01-01", "over14": true}`. 가입과 같이 본다
- 성공: 201 `GET /api/auth/me`와 같은 답. 닉네임은 서버가 짓고 `email`은 `null`이다. 바로 로그인된다. 세션 번호와 `XSRF-TOKEN`이 새로 바뀐다
- 실패: 400 `VALIDATION_ERROR` 약관이나 나이를 확인하지 않았거나 버전이 지금 것이 아닐 때, 409 `INVALID_STATE` 이미 로그인해 있을 때, 409 `GUEST_EXPIRED` 로그인해 있는 것이 시간이 지났는데 아직 지우지 못한 임시 계정일 때(둘 다 아무것도 만들지 않는다), 429 `TOO_MANY_ATTEMPTS`
- 한 IP에서 10분에 200번까지 만든다. 실패한 것은 세지 않고 가입과 따로 센다. 서버 설정 `GUEST_LIMIT_PER_IP`로 바꾼다
- 만든 때부터 24시간 뒤에 사라진다. 그때부터 채팅, 좋아요, 담기, 장바구니 수량 바꾸기, 찜, 배송지, 새 주문, 닉네임과 선택 정보 적기는 401이다. 이미 시작한 결제의 승인과 그만두기, 주문 취소, 읽기는 지우기 전까지 된다. 지우기는 [erd.md](erd.md)의 회원

### POST /api/auth/login : 로그인 (R-002) · 됨
- 누가: 누구나
- 보내는 것: `email`, `password`. 이 요청만 JSON이 아니라 폼 형식이다
- 성공: 200 `GET /api/auth/me`와 같은 답
- 실패: 401 `UNAUTHORIZED`. 이메일과 비밀번호 가운데 무엇이 틀렸는지는 알려 주지 않는다. 로그인하는 사이에 다른 기기에서 비밀번호를 바꿔도 같은 답이다. 같은 IP에서 같은 이메일로 다섯 번 틀리면 429 `TOO_MANY_ATTEMPTS`
- 막히면 맞는 비밀번호도 5분 동안 받지 않는다. 없는 이메일도 똑같이 막는다. 로그인에 성공하면 처음부터 센다

### POST /api/auth/logout : 로그아웃 (R-002) · 됨
- 성공: 200 `null`

### GET /api/auth/me : 내 정보 (R-002) · 됨
- 누가: 로그인한 사람
- 성공: 200 `{"id": 2, "email": "buyer@tcomuse.test", "nickname": "지민", "role": "BUYER", "expiresAt": null}`. 임시 계정은 `email`이 `null`이고 `expiresAt`에 사라지는 때가 온다
- 실패: 401 `UNAUTHORIZED`

### PUT /api/auth/me/nickname : 닉네임 바꾸기 (R-014) · 됨
- 누가: 소비자. 미리 만든 계정은 바꾸지 못한다
- 보내는 것: `{"nickname": "하준"}`. 쓸 수 있는 글자는 가입할 때와 같다
- 성공: 200 `null`. 로그인해 둔 다른 기기의 `GET /api/auth/me`와 전에 쓴 채팅에도 새 이름이 온다
- 실패: 400 `VALIDATION_ERROR` 쓸 수 없는 글자일 때, 409 `NICKNAME_TAKEN` 이미 쓰는 닉네임일 때, 409 `INVALID_STATE` 미리 만든 계정일 때, 401 `UNAUTHORIZED` 시간이 지난 임시 계정일 때도, 403 `FORBIDDEN` 소비자가 아닐 때

### PUT /api/auth/me/password : 비밀번호 바꾸기 (R-020) · 됨
- 누가: 소비자. 미리 만든 계정과 임시 계정은 바꾸지 못한다(409 `INVALID_STATE`, 틀린 횟수를 세지 않는다)
- 보내는 것: `{"currentPassword": "...", "newPassword": "..."}`. 새 비밀번호의 길이는 가입할 때와 같다
- 성공: 200 `null`. 이 요청을 보낸 브라우저의 로그인만 남고, 나머지는 다음 요청부터 401이며 이어 둔 웹소켓도 끊긴다
- 실패: 400 `VALIDATION_ERROR` 지금 비밀번호가 틀리거나 새 비밀번호가 맞지 않을 때. 다섯 번 틀리면 5분 동안 맞는 것도 429 `TOO_MANY_ATTEMPTS`다. 409와 401, 403은 위와 같다. 다른 기기의 로그인을 풀지 못하면 500이고 비밀번호도 바뀌지 않는다. 다만 몇 대는 이미 풀렸을 수 있다
- 바꾸는 사이에 전의 비밀번호로 들어온 로그인도 푼다. 비밀번호를 저장한 뒤에 한 번 더 푸는 것이라, 이것만 실패하면 비밀번호는 바뀐 채 200이고 서버에 경고 로그만 남는다
- 비밀번호를 잊었을 때 찾는 것은 아직 없다

### POST /api/auth/me/withdrawal : 회원 탈퇴 (R-021) · 됨
- 누가: 소비자. 미리 만든 계정은 탈퇴하지 못한다
- 보내는 것: `{"password": "..."}`. 임시 계정은 `{}`다. 임시 계정인지는 서버가 회원 표로 안다
- 성공: 200 `null`. 이메일, 닉네임, 장바구니, 알림, 선택 정보를 지우고 모든 기기의 로그인과 웹소켓을 푼다
- 실패: 400 `VALIDATION_ERROR` 비밀번호가 비었거나 틀릴 때, 429 `TOO_MANY_ATTEMPTS` 다섯 번 틀렸을 때(비밀번호 바꾸기와 함께 센다), 409 `INVALID_STATE` 결제 중이거나 환불이 끝나지 않았을 때와 미리 만든 계정일 때, 401 `UNAUTHORIZED`, 403 `FORBIDDEN` 소비자가 아닐 때. 다른 기기의 로그인을 풀지 못하면 500이고 아무것도 지우지 않는다

### GET /api/auth/me/optional-info : 내 선택 정보 (R-023) · 됨
- 누가: 소비자. 자기 것만 온다
- 성공: 200 `{"interests": ["뷰티", "식품"], "birthYear": 1999, "gender": "FEMALE", "consentedAt": "..."}`. 고르지 않은 `birthYear`와 `gender`는 `null`, `interests`는 빈 목록이다. 동의하지 않았으면 `data`가 `null`이다
- 실패: 401 `UNAUTHORIZED`, 403 `FORBIDDEN` 소비자가 아닐 때

### POST /api/auth/me/optional-info : 선택 정보에 동의하고 적기 (R-023) · 됨
- 누가: 소비자
- 보내는 것: `{"consent": "2026-12-31", "interests": ["뷰티", "식품"], "birthYear": 1999, "gender": "FEMALE"}`. `consent`는 보고 동의한 문구의 버전이고 꼭 있어야 한다. `interests`는 카테고리 이름, `gender`는 `FEMALE`이나 `MALE`이다. 셋 다 비워 둘 수 있다
- 성공: 200 `null`
- 실패: 400 `VALIDATION_ERROR` 동의가 없거나 문구가 바뀌었을 때, 없는 카테고리일 때, 출생연도가 1900년보다 앞이거나 올해 만 14세가 되지 않는 해일 때. 409 `INVALID_STATE` 이미 동의했을 때이고, 저장된 것은 그대로다. 401과 403은 위와 같다

### PUT /api/auth/me/optional-info : 동의한 선택 정보 고치기 (R-023) · 됨
- 누가: 소비자
- 보내는 것: `{"consentedAt": "...", "interests": ["식품"], "birthYear": null, "gender": null}`. `consentedAt`은 화면이 `GET`으로 읽은 것을 그대로 보낸다. 나머지 셋은 보낸 것으로 모두 바뀐다
- 성공: 200 `null`. 동의한 때와 문구의 버전은 그대로다
- 실패: 409 `INVALID_STATE` 그사이 동의를 철회했거나 철회하고 다시 동의했을 때. 아무것도 저장하지 않는다. 화면은 다시 읽어 지금 저장된 것을 보인다. 400은 위에서 동의만 뺀 것과 같다. 401과 403은 위와 같다

### DELETE /api/auth/me/optional-info : 동의 철회 (R-023) · 됨
- 누가: 소비자
- 성공: 200 `null`. 저장한 것이 모두 지워진다. 이미 없어도 200이다

### GET /api/notifications?before=번호 : 내 알림 (R-009) · 됨
- 누가: 로그인한 사람. 자기 알림만 온다
- 보내는 것: `before`는 이어서 읽을 때만 보낸다. 앞 답의 `nextBefore`를 그대로 넣는다
- 성공: 200
```json
{
  "notifications": [
    {"id": 12, "kind": "RECRUITMENT_CLOSED", "targetId": 3,
     "message": "지원한 포근상점의 1월 15일 방송 모집이 마감됐어요", "createdAt": "...", "read": false}
  ],
  "nextBefore": null
}
```
- 최근 것부터 30개씩 온다. 더 없으면 `nextBefore`가 `null`이다. 읽어도 읽음이 되지 않는다. 읽음은 아래 `POST`로 따로 보낸다
- `kind`와 `targetId`로 눌렀을 때 갈 곳을 화면이 정한다. 종류는 [erd.md](erd.md)의 알림 표에 있다. 모르는 종류면 글만 보인다
- 실패: 400 `before`가 숫자가 아닐 때, 401

### GET /api/notifications/unread-count : 안 읽은 알림 수 (R-009) · 됨
- 누가: 로그인한 사람
- 성공: 200 `{"count": 2}`. 화면이 30초마다 묻는다(결정 [#341](adr.md#4-3-데이터와-주문))
- 실패: 401

### POST /api/notifications/read : 여기까지 읽음 (R-009) · 됨
- 누가: 로그인한 사람
- 보내는 것: `{"upTo": 12}`. 화면에 뜬 가장 새 알림의 번호다
- 성공: 200 `{"count": 1}`. 번호가 `upTo`와 같거나 작은 내 알림이 모두 읽음이 되고, 그래도 남은 안 읽은 수가 온다. 목록을 보는 사이에 새로 온 것은 남는다
- 실패: 400 `VALIDATION_ERROR` `upTo`가 없을 때, 401
- 두 번 보냈을 때: 처음 읽은 때가 그대로 남는다

### 새 주소를 만들 때
- 열지 않은 주소는 모두 막힌다. 로그인하지 않았으면 401, 했으면 403이다. `SecurityConfig`에 허용할 역할을 더하고 시험한다.
- 운영자 주소는 `/api/admin/` 아래에 만든다. 이미 운영자만 쓰게 되어 있다.
- 주소 규칙은 역할만 본다. 본인의 주문이나 방송인지는 Service에서 확인한다.

### 미리 만든 계정
백엔드가 켜질 때 아래 환경변수의 비밀번호로 계정을 넣는다. 이메일은 이름 뒤에 `@tcomuse.test`가 붙는다.

| 환경변수 | 계정 |
|---|---|
| `TEST_ACCOUNT_PASSWORD` | `showhost`(수아), `buyer`(지민), `company`(포근상점), `company01`부터 `company10`까지(살구상점01~10) |
| `TEST_ADMIN_PASSWORD` | `admin`(운영자) |

- 두 값은 다르게 정한다. 같으면 구매자 비밀번호를 아는 사람이 운영자로 로그인할 수 있다.
- 위 계정의 이메일과 닉네임으로는 아무도 가입할 수 없다. 계정이 아직 없어도 막는다.
- 명단에 추가하기 전에 가입한 회원과 겹치면 [해당 계정만 건너뛴다](adr.md#시연-계정을-더할-때-기존-회원과-겹치면-그-계정만-건너뛴다).
- 비워 두면 그 계정으로 로그인할 수 없다. 값을 바꾸고 다시 켜면 비밀번호도 바뀐다. 두 경우 모두 그 계정으로 해 둔 로그인이 풀린다.
- 더미 기업 2,000곳(`seed-0002`부터)은 백엔드가 넣지 않고 `scripts/seed/companies.sql`을 돌려야 생긴다. 비밀번호는 `company`와 같고, 값을 바꾼 뒤에는 이 파일도 다시 돌린다.

## 4. 방송

### GET /api/broadcasts : 방송 중인 방송 목록 (R-105, R-110) · 됨
- 누가: 누구나
- 성공: 200 `[{"id": 1, "title": "겨울 방송", "hostNickname": "수아", "startedAt": "2026-12-26T11:00:00Z", "product": {"name": "패딩", "imageUrl": "...", "price": 90000}, "categories": ["패션"], "kindIds": [1]}]`
- 시작 전이거나 끝난 방송은 나오지 않는다. 최근에 켠 방송이 앞에 온다
- `product`는 지금 소개하는 상품이다. 아직 없으면 목록의 첫 상품이고, 담은 상품이 없으면 `null`이다
- `categories`는 담은 상품 모두의 카테고리다. 지금 소개하는 상품만의 것이 아니다. 상품 종류의 분야(`product_kinds.domain`)를 그대로 쓰되 의류, 신발, 가방·잡화는 '패션' 하나로 묶는다. 종류를 적은 상품이 없으면 빈 목록이다
- `kindIds`는 담은 상품 모두의 종류 번호다. `GET /api/products/kinds`의 `id`와 같다
- 카테고리와 종류로 거르는 것은 화면이 한다. 방송 중인 방송을 이미 모두 받았으므로 다시 묻지 않는다
- 첫 화면과 카테고리 화면은 열려 있는 동안 10초마다 다시 읽는다

### GET /api/broadcasts/replays (R-105, R-204, R-207)

- 누구나 읽는다. `productId`를 보내면 해당 상품이 편성된 방송만 남긴다. 숫자가 아니면 400이다.
- 200 응답은 종료 시각이 최근인 순서로 최대 20개인 배열이다. 녹화가 켜져 있고 영상 통로가 있는 방송 중 정상 종료 후 7일 미만인 미삭제 공개 방송을 담는다. 운영자가 읽더라도 비공개 방송은 여기와 공개 프로필에서 제외한다. 준비 여부는 방송을 열고 목차에서 확인한다.
- 각 항목은 `id`, `title`, `companyId`, `companyNickname`, `hostId`, `hostNickname`, `startedAt`, `endedAt`, `imageUrl`(첫 상품 사진 또는 `null`), `productCount`(편성 상품 수)로 구성한다.

### GET /api/profiles/{id} (R-823, R-901)

- 누구나 읽는다. 공개 상품이나 공개 방송이 있는 기업과 공개 방송이 있는 쇼호스트만 조회한다. 그 외에는 404다.
- 200 응답은 `nickname`, `role`(`COMPANY` 또는 `SHOWHOST`), `broadcasts`, `products`, `nextBefore`, `remainingVersion`을 담는다. 방송은 위와 같은 형식으로 진행 중인 방송(`endedAt`은 `null`)부터 최근 다시보기까지 최대 20개다.
- 기업은 전체 판매 상품, 쇼호스트는 진행 중이거나 다시보기가 공개된 방송에서 실제로 소개한 상품을 중복 없이 준다. 상품은 `id`, `name`, `imageUrl`, `price`, `companyNickname`, `soldOut`을 담는다. 상품 번호 내림차순 30개씩이며 다음 요청에 `before`로 `nextBefore`를 보낸다. 끝이면 `null`이다. 숫자가 아니면 400이다.

- 첫 페이지에 다음 상품이 있으면 `remainingVersion`은 나머지 공개 상품의 번호·가격·품절 여부·판매자 이름을 비교하기 위한 문자열이다. 그 외에는 `null`이다. 첫 페이지와 이 값이 같으면 펼친 나머지 페이지를 주기적으로 요청하지 않는다.

### GET /api/broadcasts/mine : 내가 맡은 방송 목록 (R-503, R-601, R-702) · 됨
- 누가: 쇼호스트와 기업. 쇼호스트는 자기가 진행하는 방송, 기업은 자기가 만든 방송이 나온다
- 성공: 200 `[{"id": 1, "title": "겨울 방송", "status": "SCHEDULED", "hostId": 1, "startedAt": null, "endedAt": null, "endReason": null, "endNote": null, "ai": null, "stars": null, "replay": "NONE", "replayAvailable": false}]`. 시작 전과 끝난 방송도 나온다
- `replayAvailable`은 공개 다시보기 대상인지 나타낸다. 준비 중도 포함한다. 비공개면 실제 진행자에게도 거짓이다. 삭제 권한은 `replay`로 따로 받는다.
- `ai`는 AI에게 맡긴 방송에만 있다. `{"step": "REVIEWING", "startsAt": "2027-01-12T11:00:00Z"}`. `step`은 아래 `ai-broadcasts`와 같다
- `stars`는 기업이 남긴 별점(R-907)이다. 평가가 없으면 `null`이다
- `hostId`는 켜고 끄는 사람이다. 기업이 직접 하는 방송이면 그 기업의 번호다
- `endNote`는 운영자가 방송을 끝내며 적은 이유다. 운영자가 끝낸 방송이 아니면 `null`이다. 시청자가 읽는 다른 답과 소식에는 넣지 않는다
- 켜져 있는 것, 시작 전, 끝난 것 순서다. 시작 전은 최근에 만든 것이, 끝난 것은 최근에 켠 것이 앞에 온다
- 실패: 401 로그인하지 않았을 때, 403 소비자나 운영자일 때

### GET /api/broadcasts/{id}/review : 방송 뒤 평가 보기 (R-907) · 됨
- 누가: 그 방송을 만든 기업과 진행한 쇼호스트. 운영자와 다른 기업은 보지 못한다(결정 #331)
- 성공: 200 `{"canReview": false, "review": {"stars": 4, "message": "차분해서 좋았어요", "reviewedAt": "..."}}`. 평가가 없으면 `review`가 `null`이고, 한마디를 적지 않았으면 `message`가 `null`이다
- `canReview`는 읽는 사람이 지금 평가를 남길 수 있는지다. 기업이 직접 진행한 방송이거나 이미 남겼거나 쇼호스트가 읽으면 `false`다
- 실패: 401, 403 소비자나 운영자일 때, 404 없는 방송이나 남의 방송일 때, 409 `INVALID_STATE` 아직 끝나지 않은 방송일 때

### POST /api/broadcasts/{id}/review : 방송 뒤 평가 남기기 (R-907) · 됨
- 누가: 쇼호스트에게 맡긴 기업
- 보내는 것: `{"stars": 4, "message": "차분해서 좋았어요"}`. `stars`는 1~5의 정수이고 꼭 있어야 한다. 한마디는 500자까지이고 비우거나 보내지 않아도 된다
- 성공: 201 위 `GET`과 같은 답. 고치거나 지울 수 없다
- 실패: 400 `VALIDATION_ERROR` 별점이 없거나 1~5의 정수가 아닐 때, 한마디가 너무 길 때, 401, 403 기업이 아닐 때, 404 없는 방송이나 남의 방송일 때, 409 `INVALID_STATE` 아직 끝나지 않았거나 직접 진행한 방송일 때, 409 `ALREADY_REVIEWED` 이미 남긴 것과 다른 평가를 보냈을 때
- 두 번 눌렀을 때: 평가는 하나만 생기고 같은 답이 온다

### GET /api/broadcasts/comparison : 방송 성과 비교 (R-603, R-610, R-612) · 됨
- 누가: 기업은 직접 진행하거나 맡긴 자사 방송, 쇼호스트는 본인이 진행한 방송. 전체 기간의 종료 방송만 센다. 요청 인자는 없다
- 성공: 200 `{"hosts":[{"name":"진행자 A","selfHosted":false,"broadcastCount":3,"recordedCount":2,"averageVisitors":12.5,"averageOrders":1.3,"averageSales":45000}],"products":[{"productId":7,"name":"니트","broadcastCount":2,"averageQuantity":1.5,"averageOrders":1,"averageSales":30000}]}`
- 진행자: 기업이 직접 진행하면 `selfHosted`가 true다. `recordedCount`는 첫 입장 기록이 있는 방송 수다. 이 방송들의 누적 시청자 수만 평균 내며 한 번도 기록이 없으면 `averageVisitors`는 null이다
- 기업: 두 목록을 모두 보낸다. 상품별로 소개 여부와 관계없이 상품을 등록한 모든 종료 방송을 센다
- 쇼호스트: `hosts`는 항상 빈 배열이다. `products`는 해당 상품 번호의 소개 시작 기록(`PRODUCT_CHANGED`)이 있는 방송만 센다. 한 방송에서 같은 상품을 여러 번 소개해도 한 회다
- 상품: 같은 이름이라도 상품 번호로 구분한다. 집계 대상 방송에 연결된 해당 상품의 주문 전체를 센다. 한 주문에 같은 상품의 여러 옵션이 있어도 주문은 한 건이고 수량과 금액은 전부 더한다
- 공통: 주문이 없던 방송도 0으로 포함한다. 한 방송당 평균 인원, 수량, 건수는 소수 첫째 자리까지, 판매 금액은 원까지 반올림한다. 방송 수가 많은 순, 동률은 이름과 번호순이다. 대상이 없는 목록은 빈 배열이다
- 실패: 401 로그인하지 않았을 때, 403 소비자나 운영자일 때

### 쇼호스트 소개와 찾기 (R-901, R-904, #364)

- `GET /api/showhosts/me`와 `PUT /api/showhosts/me`는 쇼호스트 본인만 쓴다. 응답과 저장 본문은 `{"career":"가구 방송","videoUrl":"https://www.youtube.com/watch?v=AbCdEf01234","version":1}` 모양이다. 등록 전에는 두 칸이 null이고 버전은 0이다. 수정할 때 읽은 버전을 보낸다.
- 경력은 500자까지, 영상은 HTTPS 유튜브 주소 한 개다. 빈 칸은 null로 지운다. 잘못된 입력은 400, 다른 요청이 먼저 저장했으면 409 INVALID_STATE다.
- 기업의 `GET /api/showhosts?name=검색어`는 닉네임 일부를 대소문자 구분 없이 찾는다. 생략하면 전체다. 회당 판매액 내림차순, 이력 없음은 마지막, 동률이면 닉네임과 번호순이다.
- 목록은 `id`, `nickname`, `broadcastCount`, `recordedCount`, `averageVisitors`, `averageSales`의 배열이다. 로그인한 기업이 맡긴 전체 종료 방송만 성과 비교와 같은 방식으로 센다. 입장 기록이 없으면 평균 입장자 수가 null이고, 자사 이력이 없으면 평균 판매액도 null이다.
- 기업의 `GET /api/showhosts/{id}`는 목록의 한 사람과 `career`, `videoUrl`, `hasPublicProfile`을 준다. 쇼호스트가 아니거나 없으면 404다. 모든 주소에서 비로그인은 401, 다른 역할은 403이다.

### GET /api/broadcasts/hosts : 맡길 수 있는 쇼호스트 목록 (R-701) · 됨
- 누가: 기업
- 성공: 200 `[{"id": 1, "nickname": "수아"}]`. 이름 순서다
- 실패: 401, 403 기업이 아닐 때

### POST /api/broadcasts : 방송 만들기 (R-701) · 됨
- 누가: 기업
- 보내는 것: `{"title": "겨울 방송", "hostId": 1, "productIds": [2, 1]}`. `productIds`의 순서가 소개할 순서이고, 비워도 된다
- 성공: 201 `GET /api/broadcasts/mine`의 방송 하나와 같은 답
- `hostId`는 맡길 쇼호스트다. 자기 번호를 보내면 기업이 직접 켠다
- `aiHosted`는 선택 값이다. 생략하면 일반 방송(`false`)이다. AI 쇼호스트 화면은 `true`를 보낸다. 이때 기업 본인이 아닌 진행자를 지정하면 400 `VALIDATION_ERROR`를 반환한다.
- 시각은 받지 않는다. 켤 때 시작한다
- 실패: 400 `VALIDATION_ERROR` 빈 칸, 100자가 넘는 제목, 같은 상품 두 번, 상품 50개 초과. 401, 403 기업이 아닐 때, 404 자기 상품이 아니거나 `hostId`가 쇼호스트도 자기도 아닐 때, 409 `BROADCAST_EXISTS` 같은 사람이 켤 같은 제목의 방송이 아직 시작 전일 때
- 두 번 눌렀을 때: 방송은 하나만 생기고 두 번째는 409 `BROADCAST_EXISTS`다

### GET /api/broadcasts/{id}/share · 방송 공유 (R-703, R-719)

- 로그인 없이 연다. 로그인한 사람과 운영자도 같은 공개 자료만 받는다.
- 공유 앱이 읽을 수 있도록 JSON 대신 `text/html; charset=UTF-8`로 답한다. `HEAD`는 본문 없이 같은 상태만 돌려준다. 응답은 캐시하지 않는다.
- 진행 중인 방송 또는 공개 기한 안에 숨기거나 삭제하지 않은 녹화 방송이면 200이다. `og:title`에 방송 제목을 담는다. 마지막으로 소개한 상품이나 첫 상품의 공개 사진이 있으면 `og:image`에 절대 주소를 넣는다. 3D 상품은 대표 사진 주소에서 `?model=1` 표시만 뺀다. 브라우저는 같은 사이트의 `/broadcasts/{id}`로 이동한다.
- 시작 전, 운영자 종료, 공개 불가, 기한 경과, 없는 방송은 404다. 방송 정보 없이 라이브 목록으로 가는 링크만 제공한다.

### GET /api/broadcasts/{id} : 방송 화면 열기 (R-703, R-705) · 일부 됨
- `aiHosted`는 예약할 때 정한 AI 쇼호스트 진행 여부다. `true`이고 `status`가 `LIVE`일 때만 시청 화면에 3D를 제공한다.
- 누가: 누구나. 끝난 방송과 시작 전인 방송도 열린다
- 성공: 200
```json
{
  "id": 1, "title": "겨울 방송", "status": "LIVE", "aiHosted": false, "hostId": 1, "hostNickname": "수아", "companyId": 3, "companyNickname": "포근상점",
  "startedAt": "2026-12-26T11:00:00Z", "endsAt": "2026-12-26T13:00:00Z", "endReason": null,
  "playbackUrl": "https://....m3u8", "recorded": true, "speechToText": false,
  "sound": {"off": false, "version": 0, "note": null},
  "notice": {"body": "오늘만 20% 할인", "postedAt": "2026-12-26T11:05:00Z"},
  "current": {"productId": 2, "eventId": 57, "offsetMs": 200000, "endedMs": null},
  "products": [
    {"id": 2, "name": "패딩", "imageUrl": "...", "price": 90000,
     "material": "오리털", "care": null, "sizeGuide": null, "introduced": true,
     "options": [{"id": 2, "color": null, "size": null, "stock": 5}]}
  ],
  "host": null
}
```
- `host`는 AI에게 맡긴 방송에만 있고, 사람이 하는 방송이면 `null`이다. `{"line": {...}, "sounds": ["/api/broadcasts/1/host-sounds/0f…"], "replies": [{...}]}`. `line`은 지금 하는 말로 6장의 `HOST_LINE`과 같고, 말하지 않는 동안은 `null`이다. `sounds`는 미리 받아 둘 소리, `replies`는 AI가 채팅에 한 답 최근 50개로 6장의 `HOST_REPLY`와 같다. 서버의 메모리에만 있어 백엔드를 다시 켜면 비워진다 (초안, 임시)
- `companyId`, `hostId`, `hostNickname`은 방송 중이거나 공개 다시보기 대상일 때 보낸다. 그 외에는 `null`이다. 기업이 직접 진행하면 두 번호가 같다.
- `endsAt`은 최대 방송 시간(2시간)이 지나 저절로 끝날 때다. 방송 중이 아니거나 영상을 보내지 않는 서버이면 `null`이다
- `endReason`은 `HOST`, `OPERATOR`, `TIME_LIMIT` 가운데 하나다. `TIME_LIMIT`은 최대 방송 시간이 지나 서버가 끝낸 것이다. 끝나지 않았으면 `null`이다
- `products`는 소개할 순서대로 온다. 소개하는 상품을 맨 앞에, 품절된 상품을 뒤에 놓는 일은 화면이 한다. `material`, `care`, `sizeGuide`는 기업이 적지 않았으면 `null`이다
- `companyNickname`은 상품을 파는 기업이다
- 끝난 때와 운영자가 적은 이유는 시청자 화면이 쓰지 않아 넣지 않는다. 진행한 사람과 맡긴 기업은 `GET /api/broadcasts/mine`에서 본다
- `playbackUrl`은 IVS 플레이어로 틀 주소다. 방송 중이 아니거나 영상 없이 켠 방송이면 `null`이다
- `current`는 마지막으로 소개한 상품이고, 아직 없으면 `null`이다. `endedMs`가 `null`이면 지금 소개하는 중이고, 숫자이면 다음 상품으로 넘기지 않고 설명을 끝낸 방송 시각이다
- `recorded`는 이 서버가 방송을 녹화하는지, `introduced`는 한 번이라도 소개한 상품인지다. 둘 다 참일 때 '설명 장면 보기'를 보인다. 삭제된 방송은 누구에게나, 비공개 방송은 운영자를 제외한 모두에게 `recorded`가 거짓이다.
- `speechToText`는 서버와 전체 감지 설정이 모두 켜져 있는지다. 진행 화면이 켜기 전에 알리고, 소리를 보낼지 정하는 데 쓴다
- `sound`는 위험한 말이 나와 소리가 꺼져 있는지다(결정 [#225](adr.md#4-2-영상과-소리)). 소식 `SOUND_CHANGED`와 같은 모양이고, `version`이 큰 쪽이 새것이다. `note`는 소식에만 있고 여기서는 늘 `null`이다
- 색과 크기로 나누지 않은 상품은 `options`가 하나이고 `color`와 `size`가 `null`이다. 화면은 하나뿐이면 고르는 칸을 보이지 않고, 둘부터는 하나를 골라야 주문을 보낸다. 재고가 0인 조합은 고를 수 없다
- 실패: 404 `NOT_FOUND`

### POST /api/broadcasts/{id}/entries : 시청 구간 남기기 (R-001, R-601) · 됨
- 누가: 누구나
- 보내는 것: `{"visitorId":"<UUID>","playbackId":"<UUID>","watching":true}`. 첫 번호는 브라우저가 방송별로 만들고, 두 번째는 새로 재생을 시작할 때마다 만든다. 서버가 시각을 정한다
- 재생 시작과 유지에는 true, 퇴장에는 false를 보낸다. [결정 #201](adr.md)의 간격을 따른다. 실패해도 재생은 계속하고 다음 신호로 다시 시도한다
- 성공: 200 `null`. 첫 입장은 같은 브라우저에서 한 번만 남는다
- AI가 하는 방송에는 영상이 없어, 소리가 켜져 있는 동안을 재생으로 본다. 5분 동안 보는 사람이 없으면 방송을 끝낸다 (팀 승인 전, 결정 [#315](adr.md))
- 실패: 400 필수 값이 없거나 잘못된 경우, 404 없는 방송, 409 `INVALID_STATE` 방송 중이 아닐 때

### POST /api/broadcasts/{id}/clicks : 상품 누름과 장면 보기 남기기 (R-001) · 됨
- 누가: 누구나
- 보내는 것: `{"clickId":"<UUID>","visitorId":"<UUID>","type":"PRODUCT_CLICKED","productId":3}`. `clickId`는 누를 때마다 화면이 새로 만들고, `visitorId`는 시청 구간에 보내는 것과 같은 번호다. `type`은 `PRODUCT_CLICKED`나 `SCENE_VIEWED`다. 누른 시각은 보내지 않고 서버가 정한다
- 언제: 무엇을 누름과 장면 보기로 세는지는 [결정 #278](adr.md#4-3-데이터와-주문)을 따른다. '주문 확인'과 '상품 정보'를 접는 것, '되돌리기'로 돌아간 장면은 보내지 않는다. 시작 전이거나 들어왔을 때 이미 끝난 방송에서도 보내지 않는다. 보던 중에 끝났으면 종료 소식을 놓쳤어도 보낸다. 화면을 연 뒤에 읽은 답이나 소식으로 방송 중이거나 끝난 것을 확인하기 전에 누른 것은 보내지 않는다. 화면은 답을 기다리지 않고, 실패해도 손님에게 알리지 않는다. 답을 못 받았거나 5xx면 같은 `clickId`로 두 번까지 다시 보내고, 4xx는 다시 보내지 않는다
- 성공: 200 `null`. 받았다는 뜻이고, [`broadcast_clicks`](erd.md)에는 모아서 1초쯤 뒤에 한 줄이 는다
- 두 번 보냈을 때: 같은 `clickId`면 200이고 줄은 늘지 않는다. 그래서 답을 못 받았으면 같은 번호로 다시 보낸다. 끝난 지 5분이 지난 뒤에 다시 보내면 409지만 처음 남은 줄은 그대로다
- 실패: 400 필수 값이 없거나 모르는 `type`, 404 없는 방송이나 이 방송에 없는 상품, 409 `INVALID_STATE` 켜지 않았거나 끝난 지 5분이 지난 방송, 503 `CLICK_UNAVAILABLE` 저장을 기다리는 것이 5만 개까지 찼을 때
- 리포트의 `timeline`에는 넣지 않는다. 리포트에 숫자로 넣는 모양은 그 화면을 만들 때 정한다

### POST /api/broadcasts/{id}/ingest : 영상 보낼 곳 받기 (R-702) · 됨
- 누가: 이 방송을 진행하는 쇼호스트나 기업. 켜기 전과 방송 중에 부른다
- 성공: 200 `{"endpoint": "...", "streamKey": "..."}`. 처음 부르면 이 방송의 통로(IVS 채널)를 만들고, 그 뒤로는 같은 것을 준다. 영상을 보내지 않는 서버(`IVS_ENABLED=false`)이면 `null`이다
- `streamKey`를 아는 사람은 누구나 이 방송에 영상을 보낼 수 있다. 화면, 로그, DB에 남기지 않는다
- 화면은 영상이 이어진 뒤에 아래의 `start`를 부른다. 들어온 시청자가 빈 화면을 보지 않게 하려는 것이다
- 실패: 401, 403 쇼호스트도 기업도 아닐 때, 404 진행하지 않는 방송, 409 `INVALID_STATE` 끝난 방송, 503 `VIDEO_UNAVAILABLE` AWS가 답하지 않을 때

### GET /api/broadcasts/{id}/host-sounds/{key} : AI 진행자의 소리 받기 (R-1005) · 초안
- 누가: 누구나. AI가 진행하고 있는 방송의 소리만 열린다
- 성공: 200 소리 파일(MP3). `key`는 말과 목소리로 정해져 내용이 바뀌지 않는다. 브라우저가 1시간 동안 다시 받지 않는다
- 아직 만드는 중인 소리이면 다 될 때까지 기다렸다가 준다(최대 10초, 임시). 긴 말의 뒤쪽은 앞쪽을 말하는 동안 만든다
- 실패: 404 `NOT_FOUND`

### POST /api/broadcasts/{id}/start : 방송 켜기 (R-702) · 됨
- 누가: 이 방송을 진행하는 쇼호스트나 기업
- 성공: 200 `{"status": "LIVE", "startedAt": "..."}`. 이미 켜져 있으면 처음 켠 때를 준다. 기다리던 모두에게 `BROADCAST_STARTED`가 한 번 간다
- 실패: 401, 403 쇼호스트도 기업도 아닐 때, 404 진행하지 않는 방송, 409 `INVALID_STATE` 끝난 방송이거나, 대본을 승인하지 않았거나, 정한 시각이 되지 않았거나, 그 시각에서 10분이 넘게 지났거나, 진행자의 첫 소리가 준비되지 않은 AI 방송

### GET, POST /api/admin/speech-settings · 전체 방송 음성 욕설 감지 (R-501)
- 운영자만 조회하고 저장한다. POST는 `{"enabled":false}`처럼 원하는 상태를 보낸다.
- 두 요청 모두 200과 `{"enabled":true,"serverEnabled":false,"revision":0}` 형태로 답한다. 차례로 운영자가 정한 값, 백엔드 음성 인식 허용 여부, 설정 변경 횟수다. 첫 값은 켜짐이다. 이 요청으로 서버의 배포 설정은 바뀌지 않는다.
- 로그인하지 않으면 401, 운영자가 아니면 403, 값이 빠졌거나 비어 있으면 400이다.

### POST /api/broadcasts/{id}/speech-ticket : 말소리를 보낼 표 받기 (R-706) · 됨
- 누가: 이 방송을 진행하는 쇼호스트나 기업. 방송 중에 부른다
- 성공: 200 `{"ticket": "..."}`. 부를 때마다 새 표를 주고, 앞의 표는 쓸 수 없게 된다. 서버 또는 운영자가 음성 감지를 껐으면 `null`이다. 화면은 방송의 `speechToText`가 `false`이면 표를 요청하지 않는다
- 표를 7장의 `/stt-ws`에 낸다. 표를 아는 사람은 누구나 이 방송인 척 말할 수 있다. 주소, 화면, 로그, DB에 남기지 않는다
- 실패: 401, 403 쇼호스트도 기업도 아닐 때, 404 진행하지 않는 방송, 409 `INVALID_STATE` 방송 중이 아닐 때

### GET /api/broadcasts/{id}/speech-listening : 어느 창에서든 말을 듣고 있는지 (R-502) · 됨
- 누가: 그 방송의 진행자. 준비 중과 방송 중에 5초마다 묻는다. 소리가 꺼졌는데 이 창은 듣지 않고 있을 때는 3초마다 묻는다
- 성공: 200 `{"listening":true,"speechToText":true,"revision":0}`. 감지 여부와 설정 변경 횟수도 함께 준다. 지금 설정으로 AI 엔진이 10초 안에 듣고 있다고 알렸으면 `listening`이 참이다. 듣던 창이 닫히면 늦어도 10초 뒤, 새 표를 받으면 바로 `false`가 된다
- `false`이거나 답이 없는 채로 30초가 지나면 화면이 `lost`로 소리를 켠다
- 실패: 401, 403 쇼호스트나 기업이 아닐 때, 404 남의 방송이거나 없는 방송

### POST /api/broadcasts/{id}/current-product : 소개하는 상품 바꾸기 (R-304, R-004) · 됨
- 누가: 이 방송을 진행하는 쇼호스트나 기업
- 진행 화면은 `{"productId": 2, "eventId": 55}`처럼 마지막 소개나 종료의 번호를 함께 보낸다. 첫 소개 전이면 0이다. 그사이 다른 상품으로 바뀌었으면 409 `INVALID_STATE`다. 기존 앱의 `productId`만 있는 요청도 받는다.
- 성공: 200 `{"productId": 2, "eventId": 57, "offsetMs": 200000, "endedMs": null}`. 이미 소개하는 상품이면 새로 남기지 않고 처음의 답을 준다. 바뀌면 모두에게 `PRODUCT_CHANGED`가 간다
- `offsetMs`가 그 상품의 설명 장면이 시작하는 곳이다
- 실패: 400 `VALIDATION_ERROR` 상품 번호가 없을 때, 401, 403 쇼호스트나 기업이 아닐 때, 404 맡지 않은 방송이거나 이 방송에 없는 상품, 409 `INVALID_STATE` 방송 중이 아닐 때

### POST /api/broadcasts/{id}/current-product/end : 상품 설명 끝내기 (R-304, R-201) · 됨
- 누가: 이 방송을 진행하는 쇼호스트나 기업
- 본문에 화면에서 본 소개의 `{"eventId":57}`을 보낸다. 다른 소개가 시작됐으면 409 `INVALID_STATE`다. 기존 앱의 본문 없는 요청도 받는다.
- 성공: 200 `{"productId": 2, "eventId": 61, "offsetMs": 200000, "endedMs": 310000}`. 이미 끝냈으면 처음 끝낸 때를 준다. 모두에게 `PRODUCT_CHANGED`가 간다
- `endedMs`에서 그 상품의 설명 장면이 끝난다. 끝낸 상품을 다시 소개하면 새로 시작한다
- 실패: 401, 403 쇼호스트나 기업이 아닐 때, 404 맡지 않은 방송, 409 `NOT_INTRODUCED` 아직 소개한 상품이 없을 때, 409 `INVALID_STATE` 방송 중이 아닐 때

### POST /api/broadcasts/{id}/notice : 공지 올리기 (R-713) · 됨
- 누가: 이 방송을 진행하는 쇼호스트나 기업
- 보내는 것: `{"body": "오늘만 20% 할인"}`. 1자부터 100자까지. 줄바꿈은 띄어쓰기로 바꾼다
- 성공: 200 `{"body": "오늘만 20% 할인", "postedAt": "..."}`. 앞의 공지는 내려가고 모두에게 `NOTICE_CHANGED`가 간다
- 실패: 400 비었거나 100자를 넘을 때, 401, 403 쇼호스트나 기업이 아닐 때, 404 맡지 않은 방송, 409 `INVALID_STATE` 방송 중이 아닐 때
- 두 번 보냈을 때: 지금 공지와 같은 글이면 처음 올린 때를 주고 소식은 가지 않는다
- 공지를 내리기만 하는 것은 아직 없다. 새 공지로 바꾸거나 방송이 끝나면 화면에서 내려간다. 끝난 방송을 읽어도 마지막 `notice`는 온다

### POST /api/broadcasts/{id}/end : 방송 끝내기 (R-702) · 됨
- 누가: 이 방송을 진행하는 쇼호스트나 기업
- 성공: 200 `{"status": "ENDED", "endedAt": "...", "endReason": "HOST"}`. 이미 끝났으면 처음 끝난 때를 준다. 보던 모두에게 `BROADCAST_ENDED`가 한 번 간다
- 실패: 401, 403 쇼호스트도 기업도 아닐 때, 404 진행하지 않는 방송, 409 `INVALID_STATE` 켠 적 없는 방송

### DELETE /api/broadcasts/{id}/replay (R-207, #391) · 초안

- 운영자 또는 방송을 직접 진행한 회원이 기존 로그인 세션과 CSRF 토큰으로 요청한다. 본문은 없다. 내 방송과 운영자의 끝난 방송 목록에는 `replay`가 온다. `DELETABLE`은 준비 중을 포함한 삭제 대상, `DELETED`는 삭제함, `NONE`은 그 외다. 맡기기만 한 기업은 항상 `NONE`이다.
- 성공은 200과 빈 데이터다. 같은 방송을 다시 삭제해도 처음 삭제한 시각을 유지한다. 이후 목차는 `NONE`과 빈 목록, 장면과 기존 재생 목록은 409 `INVALID_STATE`를 반환한다. 삭제된 방송의 상세 응답은 `recorded`가 거짓이다.
- 로그인하지 않으면 401, 구매자 또는 CSRF 검증 실패는 403, 없는 방송이거나 다른 진행자의 방송이면 404다. 시작 전, 방송 중, 운영자 종료, 기한 만료, 영상 채널 없음은 409다.

### GET /api/broadcasts/{id}/timeline (R-201, R-206, R-207) · 초안

누구나 읽는다. 성공하면 `{"availability":"READY","marks":[{"productId":2,"topic":"소재·성분","offsetMs":128000}],"replay":null}`을 받는다. 시각은 방송 시작 후 밀리초다. 기록 중에 상품을 선택하거나 소개 도중 켜면 그 시점에 '상품 소개'를 적는다. 꺼진 동안에는 소개 이력에서 장면을 추가하지 않는다. 이전에 AI가 판단한 '소개 시작'은 남는다. 자막은 포함하지 않는다.

- 비공개이면 운영자 세션만 목차와 영상을 읽는다. 그 외에는 `{"availability":"NONE","marks":[],"replay":null}`이 온다. 전체 재생 목록과 상품별 장면 조회·재생 목록은 기존 주소로 요청해도 409 `INVALID_STATE`다. 삭제·만료·운영자 종료에는 운영자도 예외가 없다.
- 방송 중에는 목차가 있으면 `READY`다. 녹화가 늦으면 장면 요청 때 준비 중이라는 답을 받을 수 있다.
- 종료 후에는 재생 가능한 녹화가 있으면 `READY`다. 이때 `replay`는 `{"url":"/api/broadcasts/1/scenes/full/playlist.m3u8","durationMs":60000}`이고 `marks`는 비어 있을 수 있다. 나머지 상태와 방송 중에는 `replay`가 null이다.
- `PREPARING`은 첫 소개나 녹화를 기다리는 상태다. `NONE`은 볼 수 있는 장면이 없다. 운영자 종료, 종료 후 7일 경과, 녹화 채널 없음도 포함한다. 종료 시각까지 녹화가 도착했으나 방송 안에 온전히 들어온 조각이 없을 때도 `NONE`이다.
- 없는 방송은 404, 녹화 조회 실패는 503이다.

### GET, POST /api/broadcasts/{id}/timeline/settings (R-206, R-706) · 초안

시작 전이나 방송 중에 진행자가 읽고 바꾼다. 기업이 직접 진행하면 그 기업도 된다. 로그인하지 않으면 401, 구매자는 403, 다른 진행자는 404, 종료 후에는 409다. 변경에는 기존 CSRF 검사를 적용한다.

- GET은 `enabled`, `autoSwitch`, 설정 버전 `revision`(UUID), `speechAvailable`(음성 인식 설정), 선택할 주제 `topics`를 준다. 중단 사유 `stopReason`은 연결·키가 없는 `UNAVAILABLE`, 비용 한도 `LIMIT`, 분석 실패 `FAILED`, 중단 사유가 없으면 null이다. `enabled`는 저장된 기록 여부이고 `autoSwitch`는 항상 거짓이다. 연결을 잃어도 기록 설정을 끌 수 있다.
- `analyzing`은 분석 중 여부, `waiting`은 처리 전 자막 수다. `lastCaptionMs`, `lastExcludedMs`는 최근에 받은 자막과 제외한 자막의 방송 시각이다. `lastAnalysis`는 `{"offsetMs":128000,"productId":2,"topics":["색상"],"action":"NONE"}`처럼 온다. 서버 재시작과 기록 설정 변경 뒤에도 마지막 분석은 첫 발화부터 최대 7일 보존한다. 해당 구간을 뒤늦게 제외하면 지운다. 기록이 없으면 해당 값은 null이다.
- 새 분석의 `action`은 `NONE`이다. 이전 기록의 `START`, `SWITCH`, `END`, `LATE`도 읽는다. 마지막 소개 구간에 주제가 없으면 `productId`는 null이다. 실제 구매 대상은 방송 상세와 `PRODUCT_CHANGED`로 확인한다.
- POST는 `{"enabled":true,"autoSwitch":false,"revision":"<GET에서 받은 UUID>"}`를 보낸다. 끌 때는 `enabled`도 거짓이다. 이전 앱에서 둘 다 참으로 보내면 기록만 켠다. `autoSwitch`만 참이면 400이다. 이전 앱은 버전을 생략할 수 있다. 다른 창에서 먼저 바꿨거나 연결 또는 분석 비용 한도가 부족할 때 켜면 409다. 다시 켤 수 있는지는 현재 방송과 한국 날짜 기준 일일 잔액을 확인한다. 성공하면 200과 빈 데이터가 온다.

### GET, POST /api/broadcasts/{id}/timeline/marks (R-206, R-304) · 초안

방송 중인 진행자만 쓴다. 설정과 같은 인증·권한 검사를 한다. 영상 유무와 관계없이 읽고 교정할 수 있다.

- GET은 최신순으로 `marks`(목차)와 `introductions`(시청자에게 실제로 표시한 상품 이력)를 돌려준다. 목차 한 건은 `{"productId":2,"topic":"색상","offsetMs":128000,"manual":true}`다. 판매자 선택으로 남긴 소개와 직접 추가하거나 고친 주제는 `manual`이 참이다. 공개 목차에는 작성 방식을 보내지 않는다. 이력은 기존 `current`와 형식이 같다.
- 추가할 때는 `{"productId":2,"topic":"색상","eventId":57,"revision":"<설정에서 받은 UUID>"}`를 POST한다. 기록 중이고 현재 소개와 설정 버전이 일치해야 한다. 꺼졌거나 연결과 음성 인식이 중단되면 409다. 이전 앱은 버전을 생략할 수 있다. 서버가 방송 시각을 적는다.
- 수정할 때는 `eventId`와 `revision` 대신 `original`에 처음 읽은 목차 한 건 전체를 넣는다. 기존 목차는 기록을 꺼도 수정·삭제할 수 있다. 상품과 주제만 바꿀 수 있다. 성공하면 추가·수정한 한 건이 온다. 삭제는 `POST /api/broadcasts/{id}/timeline/marks/remove`에 원래 목차 한 건을 그대로 보낸다. 성공하면 200과 빈 데이터가 온다.
- 목록 밖의 주제는 400이다. '상품 소개'와 '소개 시작'은 기존 항목을 고칠 때만 유지할 수 있다. 다른 방송 상품은 404, 소개나 원본이 바뀌었거나 같은 시각의 같은 상품·주제가 이미 있으면 409다.

### /api/admin/timeline (R-011, R-514, R-706) · 초안

운영자만 쓴다. 로그인과 권한이 없으면 각각 401, 403이다. 변경과 자막 조회에는 기존 CSRF 검사를 적용한다.

- `GET /key`는 키 등록 여부만 참·거짓으로 보낸다. `POST /key`는 본문의 `value`에 공백 없는 출력용 ASCII 16~480자를 받는다. AWS에 등록한 뒤 이전 키를 비활성화한다. 값이 잘못되면 400, 저장에 실패하면 500이다.
- `DELETE /key`는 사용 중인 키를 끊고 방송별 분석을 끈다. 교체와 삭제는 200과 빈 데이터를 돌려준다. 원문은 다시 주지 않는다.
- `POST /{id}/captions`는 방송 번호와 `{"reason":"REPORT"}`를 받는다. 신고 확인 `REPORT`, 분쟁 처리 `DISPUTE`, 장애 복구 `RECOVERY` 외에는 400이다. 조회를 기록하고 기한 안의 `offsetMs`, `maskedText` 목록을 보낸다.

### GET /api/broadcasts/{id}/scenes/full?atMs=600000 (R-604, #360)

- 전체 다시보기와 같은 접근 기준이다. 비공개 영상은 위치 조회와 재생 목록 요청 모두 운영자 세션이 필요하다. `atMs`는 방송 시작부터 흐른 밀리초다. 0 이상이고 방송 길이보다 작아야 한다. 상품 소개가 없어도 된다.
- 성공하면 200과 `{"url":"/api/broadcasts/1/scenes/full/playlist.m3u8?atMs=600000&positionMs=480000","positionMs":480000}`을 보낸다. `positionMs`는 실제 재생 목록의 앞 조각 길이를 더하고 해당 조각 안에서 지난 시간을 더한 밀리초다. 조각의 끝은 포함하지 않는다.
- 시각이 빠지거나 범위를 벗어나면 400, 방송이나 그 시각의 녹화가 없으면 404, 준비 중은 409 `SCENE_NOT_READY`다. 공개 제한과 조회 실패는 아래 전체 다시보기와 같다.

### GET /api/broadcasts/{id}/scenes/full/playlist.m3u8 (R-207, #398)

- 공개된 방송은 비회원도 목차의 `replay.url`에서 전체 녹화의 HLS 재생 목록을 받는다. 영상은 기존 장면과 같은 경로로 받는다. 전체 영상과 상품별 장면은 방송 시작 전이나 종료 후에 걸친 조각을 제외한다. 재생 길이는 남은 조각의 합이다.
- 재생 목록을 요청할 때 공개 여부를 다시 확인한다. 없는 방송은 404, 방송 중·공개 불가·삭제·만료는 409 `INVALID_STATE`, 녹화 준비 중은 409 `SCENE_NOT_READY`, 녹화 조회 실패는 503 `VIDEO_UNAVAILABLE`이다.
- #360에서 받은 주소는 `atMs`와 `positionMs`를 함께 보낸다. 하나만 있으면 400, 다시 계산한 위치가 바뀌었으면 409 `SCENE_NOT_READY`로 거절한다. 둘 다 없으면 기존 전체 재생과 같다.

### GET /api/broadcasts/{id}/scenes/{productId} : 놓친 설명 장면 찾기 (R-201, R-203, R-206, R-207) · 됨
- 누가: 누구나. 시각을 빼면 방송 중에만 된다. 목차에서 고른 장면은 `?atMs=128000`처럼 보낸다. 진행자 종료와 시간 만료 후 7일 안에도 목차와 같은 공개 조건으로 볼 수 있다. 응답의 재생 목록 주소에도 같은 값이 붙는다. 장면과 재생 목록은 녹화 조회 전후로 방송 공개 여부를 확인한다. 시각을 지정하면 두 번 모두 저장된 목차도 확인한다. 판매 이력만 남은 시각은 열지 않는다.
- 성공: 200 `{"productId": 2, "offsetMs": 200000, "url": "/api/broadcasts/1/scenes/2/playlist.m3u8"}`. 시각을 빼고 여러 번 소개했으면 가장 길게 소개한 장면이다
- `url`은 IVS 플레이어로 틀 재생 목록이다. 봉투에 담지 않고 HLS(영상을 조각내 보내는 형식) 그대로 온다. 영상 조각은 CloudFront의 주소다
- 실패: 404 `NOT_FOUND` 없는 방송이거나 이 방송에 없는 상품, 409 `NOT_INTRODUCED` 소개하지 않은 상품, 409 `SCENE_NOT_READY` 진행 중인 장면이 6초 미만이거나 요청한 부분에 녹화가 없을 때, 409 `INVALID_STATE` 공개 대상이 아닐 때, 503 `VIDEO_UNAVAILABLE` S3가 답하지 않을 때

### POST /api/admin/broadcasts/{id}/end : 운영자가 방송 끝내기 (R-505, R-502) · 됨
- 누가: 운영자
- 보내는 것: `{"note": "위험한 말을 되풀이함"}`. 쇼호스트와 기업이 읽는 이유다. 앞뒤 빈칸은 지우고 센다
- 성공: 200 `{"status": "ENDED", "endedAt": "...", "endReason": "OPERATOR", "endedNow": true}`. 보던 모두에게 `BROADCAST_ENDED`가 한 번 간다. 소식에는 이유도 운영자도 넣지 않는다
- 이미 끝난 방송이면 처음 끝난 때와 종류를 그대로 주고 `endedNow`가 `false`다. 이때 `note`는 저장하지 않는다
- 실패: 400 `VALIDATION_ERROR` 이유가 비었거나 200자를 넘을 때, 401, 403 운영자가 아닐 때, 404 없는 방송, 409 `INVALID_STATE` 켠 적 없는 방송

### 운영 콘솔 페이지 번호 조회 (#469)

- 끝난 방송(`paged=true`), 상품 검수 대기와 처리 이력에 선택값 `page`를 붙이면 1부터 시작하는 페이지 번호로 읽는다. 0 이하이거나 기존 위치 값(`before` 또는 대기의 `after`)과 함께 보내면 400이다. 생략하면 기존 응답을 유지한다.
- 번호로 읽으면 응답에 `"pagination":{"page":2,"pageSize":20,"totalCount":21}`을 더한다. 검수 대기는 배열 대신 `{items, pagination}`으로 준다. `totalCount`는 같은 검색·상태 조건의 전체 건수다. 페이지 크기는 검수 대기 50건, 나머지는 20건이다. 범위를 넘으면 마지막 페이지를 주고, 결과가 없으면 1페이지에 빈 배열과 0건을 준다.

### GET /api/admin/broadcasts/ended (R-503, R-207, #420)

- 운영자만 읽는다. 매개변수 없이 호출하면 기존과 같이 최근 20건을 배열로 준다. 새 콘솔은 `paged=true`를 붙여 20건씩 읽는다. 로그인하지 않으면 401, 운영자가 아니면 403이다.
- `paged=true`의 200 응답 예시는 `{"broadcasts":[{"id":12,"title":"겨울 방송","endedAt":"2026-12-31T06:00:00Z","endReason":"HOST","endNote":null,"replay":"DELETABLE","replayHidden":true}],"nextBefore":null,"warnings":[],"recordingEnabled":true}`이다.
- `endNote`는 운영자가 끝낸 방송에만 있다. `warnings`는 이 페이지 방송의 걸린 말을 아래와 같은 형식으로 담는다. `replay`는 위의 다시보기 삭제 API와 같은 구분을 쓴다. `replayHidden`은 관리 가능한 비공개 영상에서만 참이다. 서버 녹화가 꺼져 있으면 `recordingEnabled`가 거짓이다. 개별 녹화의 준비 여부는 시청 화면에서 확인한다.
- `q`는 최대 200자로 제목 일부(대소문자 무시)나 방송 번호(`12`, `#12`)를 찾는다. `reason`은 `HOST`, `TIME_LIMIT`, `OPERATOR` 중 하나다. `visibility`는 `PUBLIC` 또는 `PRIVATE`로 관리 가능한 방송만 고른다. 생략하면 삭제·만료 등도 포함한다.
- 종료 시각, 방송 번호 순으로 최신부터 준다. `oldest=true`이면 오래된 순이다. 다음 요청의 `before`에 마지막 방송 번호인 `nextBefore`를 보내고 검색·정렬 조건을 유지한다. 끝이면 `null`이다. 0 이하의 번호나 잘못된 필터 값은 400이다.

### PUT /api/admin/broadcasts/{id}/replay-visibility (R-207, R-503, #420)

- 운영자 세션과 CSRF 토큰이 필요하다. 본문은 `{"visibility":"PRIVATE"}` 또는 `{"visibility":"PUBLIC"}`이다. 준비 중에도 변경할 수 있다. 같은 값을 다시 보내도 200과 빈 데이터를 주며 처음 기록한 시각은 유지한다.
- 잘못된 값이나 누락은 400, 로그인하지 않으면 401, 권한 또는 CSRF 검증 실패는 403, 방송이 없으면 404다. 정상 종료 전, 운영자 종료, 영상 통로 없음, 삭제, 종료 후 7일 경과는 409 `INVALID_STATE`다.

### GET /api/admin/broadcasts/speech-warnings : 방송마다 걸린 말 (R-503) · 됨
- 누가: 운영자
- 성공: 200 `[{"broadcastId": 1, "kind": "PROFANITY", "word": "...", "spokenAt": "...", "releasedAt": "...", "releasedBy": "CORRECTED"}]`. 방송 중인 방송과 최근에 끝난 방송 20개의 것이 걸린 순서로 온다
- `releasedBy`는 바로잡음(`CORRECTED`), 쇼호스트가 직접 풂(`HOST`), 말을 들을 수 없어 저절로 풀림(`LOST`), 방송이 끝남(`ENDED`)이다. 아직 풀리지 않았으면 `releasedAt`과 함께 `null`이다
- 실패: 401, 403 운영자가 아닐 때

### GET /api/broadcasts/{id}/speech-warnings : 풀리지 않은 위험한 말 (R-502) · 됨
- 누가: 그 방송의 진행자
- 성공: 200 `{"version": 1, "open": [{"id": 5, "kind": "PROFANITY", "word": "...", "reason": "욕설이나 비하하는 말이에요.", "advice": "...", "spokenAt": "..."}], "released": null}`. `open`이 비어 있지 않으면 화면이 소리를 끈다
- `reason`은 까닭, `advice`는 고쳐 말할 글이다. `released`는 소식에만 있고 여기서는 늘 `null`이다
- 실패: 401, 403 쇼호스트나 기업이 아닐 때, 404 남의 방송이거나 없는 방송

### POST /api/broadcasts/{id}/speech-warnings/release : 소리 다시 켜기 (R-502) · 됨
- 누가: 그 방송의 진행자
- 보내는 것: `{"ids": [5], "lost": false}`. `ids`는 화면에 보이던 것이다. 그사이 새로 걸린 말은 풀리지 않는다. `lost`는 말을 들을 수 없어 화면이 저절로 푸는 것이고, 쇼호스트가 '잘못 걸렸어요'를 눌렀으면 `false`다
- 성공: 200 `GET`과 같은 모양
- 실패: 400 `ids`가 비었거나 200개를 넘을 때, 401, 403, 404 남의 방송이거나 없는 방송, 409 `INVALID_STATE` 방송 중이 아닐 때
- 두 번 눌렀을 때: 처음 푼 때와 방법이 그대로 남고, 지금 상태가 온다

### GET /api/broadcasts/{id}/chats : 채팅 읽기 (R-704) · 됨
- 누가: 누구나. 끝난 방송의 채팅도 읽는다
- 성공: 200 `[{"id": 121, "clientId": null, "nickname": "지민", "body": "세탁기 돌려도 돼요?", "offsetMs": 240000}]`. 최근 50개이고 오래된 글이 앞에 온다. `clientId`는 읽는 사람이 쓴 글에만 있고, 남의 글이거나 로그인하지 않았으면 `null`이다. 탈퇴한 회원의 글은 `nickname`이 `탈퇴한 회원`이다
- 실패: 404 `NOT_FOUND`
- 쓰는 것은 웹소켓으로 한다(6장)

### GET /api/broadcasts/{id}/like : 좋아요 수 읽기 (R-704) · 됨
- 누가: 누구나. 끝난 방송의 수도 읽는다
- 성공: 200 `{"count": 12, "mine": true}`. `mine`은 읽는 사람이 눌렀는지이고, 로그인하지 않았으면 늘 `false`다
- 실패: 404 `NOT_FOUND`
- 읽은 뒤에 바뀐 수는 6장의 `LIKES_CHANGED`로 온다

### PUT /api/broadcasts/{id}/like : 좋아요 누르기 (R-704) · 됨
### DELETE /api/broadcasts/{id}/like : 좋아요 취소하기 (R-704) · 됨
- 누가: 로그인한 사람. 방송 중에만 된다
- 보내는 것: 없음
- 성공: 200 `null`. 1초쯤 뒤 모두에게 `LIKES_CHANGED`가 간다
- 실패: 401, 404 없는 방송, 409 `INVALID_STATE` 방송 중이 아닐 때
- 두 번 보냈을 때: 이미 누른 것을 또 누르거나 누르지 않은 것을 취소해도 200이고 수는 그대로다. 그래서 답을 못 받았으면 그냥 다시 보낸다

### GET /api/broadcasts/{id}/live-metrics : 방송 중 실적 보기 (R-607) · 일부
- 누가: 방송을 만든 기업과 담당 진행자. 방송 중에만 읽는다. 운영자도 실시간 실적은 볼 수 없다
- 성공: 200 `{"viewerCount":1284,"likeCount":356,"orderCount":87,"salesAmount":4350000}`
- 현재 시청자: 퇴장하지 않고 마지막 신호가 10초 이내인 브라우저 수다. 같은 브라우저의 여러 탭은 하나로 센다. 좋아요는 지금 남은 수다. 각각 없으면 0이다
- 주문과 판매 금액: 해당 방송의 주문 건수와 주문 당시 금액 합계다. 한 주문에 여러 상품이 있어도 한 건이다. 없으면 모두 0이다. 취소분 차감과 여러 방송에 걸친 주문의 방송별 분리는 각 주문 기능이 도입된 뒤 연동한다
- 실패: 401 비로그인, 403 소비자·운영자, 404 없거나 남의 방송, 409 `INVALID_STATE` 시작 전·종료 후

### GET /api/broadcasts/{id}/report : 리포트 숫자와 시간순 기록 보기 (R-601, R-602, R-603, R-606, R-610) · 됨
- 누가: 끝난 방송의 기업과 담당 쇼호스트, 운영자. 운영자는 모든 방송의 리포트를 읽는다
- 성공: 200 `{"visitorCount": 3, "peak": {"count": 2, "offsetMs": 45000}, "durationMs": 1200000, "trend": [...], "averageWatchMs": 320000, "chatCount": 24, "productClicks": {"visitorCount": 2, "totalCount": 4}, "sceneViews": {"visitorCount": 1, "totalCount": 2}, "products": [...], "orderCount": 1, "salesAmount": 90000, "endReason": "HOST", "timeline": [...]}`
- 전송: 요청의 `Accept-Encoding`이 gzip을 허용하면 성공 본문을 gzip으로 압축하고 `Content-Encoding: gzip`을 보낸다. 헤더가 없거나 gzip을 거절하면 원본 JSON을 보낸다. 두 응답 모두 `Vary: Accept-Encoding`을 보낸다. 추이와 시간순 기록을 생략하지 않는다
- 추이: `durationMs`는 전체 방송 길이, `trend`는 인원이 바뀐 시점의 `{count, offsetMs}` 배열이다. 그 시점부터 다음 변경 전까지 같은 인원이다. `averageWatchMs`는 겹치는 탭을 합친 총 시청 시간(밀리초)을 누적 방문자 수로 나눈 몫이다. 최고점이 없으면 추이는 빈 배열, 평균은 null이다
- 시청자 반응: `productClicks`는 상품 누름, `sceneViews`는 지난 설명 장면 재생이다. 각각 `visitorCount`는 방송 전체에서 중복을 뺀 브라우저 수, `totalCount`는 저장된 횟수다. 같은 브라우저가 여러 상품에 반응해도 종류별로 한 명이다. 소개 시간 밖과 종료 후 5분까지 받은 기록도 저장된 뒤 다시 열면 반영된다
- 상품: `products`는 방송 상품 순서의 `{name, introducedMs, newVisitorCount, clickerCount, sceneViewerCount, buyerCount, orderCount, salesAmount}` 배열이다. `introducedMs`는 소개부터 다음 변경·설명 종료·방송 종료까지 합친 시간이며 소개 기록이 없으면 null이다
- 상품별 반응: `clickerCount`는 상품을 누른 브라우저 수, `sceneViewerCount`는 그 상품의 지난 설명을 다시 본 브라우저 수다. 각각 방송에 해당 종류의 기록이 없으면 전체 객체와 모든 상품의 해당 값이 null이다. 다른 상품에만 같은 종류의 기록이 있으면 0이다. 브라우저 번호와 개별 반응은 응답에 넣지 않는다
- 소개 중 신규 입장: `newVisitorCount`는 이 상품을 소개하는 동안 방송에 처음 들어온 브라우저 수다. 소개 시작 시각은 포함하고 끝 시각은 뺀다. 반복 소개는 합치고 재입장은 빼며, 소개 기록이 없거나 방송 전체에 입장 기록이 없으면 null이다. 기록은 있지만 해당 구간에 첫 입장이 없으면 0이다
- 상품별 구매: `buyerCount`는 이 방송에서 해당 상품을 산 계정 수다. 소개 시간 밖의 구매도 포함하고 같은 계정의 여러 주문과 옵션은 한 명으로 센다. `orderCount`는 상품마다 주문 하나를 한 번 세고 `salesAmount`는 주문 당시 단가와 수량을 곱해 합산한다. 주문이 없으면 셋 다 0이다. 여러 상품을 함께 산 주문 때문에 상품별 건수 합은 전체보다 클 수 있다
- 채팅: `chatCount`는 해당 방송에 저장된 채팅 수다. 차단한 채팅은 별도로 센다
- 최고점: 동시에 본 최대 인원과 처음 그 인원에 도달한 방송 시각이다. 같은 시각의 퇴장과 입장은 함께 반영한다. 구간 기록이 없거나 첫 입장만 있는 사람이 섞이면 `peak`는 null이다. 브라우저와 재생 번호는 보내지 않는다
- 입장: [방송 기록](erd.md)의 `ENTERED`를 센다. 익명도 포함한다. 입장 기록이 한 줄도 없으면 `visitorCount`는 `null`이고 화면은 '기록 없음'을 보여 준다
- 구매: 이 방송의 주문 수와 주문 금액 합계다. 취소한 만큼은 이 숫자, 상품별 숫자, 시간순 기록에서 모두 빠지고, 모두 취소한 주문은 세지 않는다. 주문이 없으면 둘 다 0이다. 리포트를 열 때마다 다시 센다
- 종료 이유: 방송 상세와 같은 `endReason`이다. 최대 방송 시간이 지나 저절로 끝났으면 `TIME_LIMIT`이다
- 시간순 기록: `timeline`은 방송 시작 후 지난 밀리초(`offsetMs`) 순이다. 같은 시각에는 시작, 그 밖의 방송 기록, 구매, 종료 순으로 보인다. 같은 그룹 안에서는 기록 번호 순이다. 기록이 없으면 빈 배열이다
- 한 줄의 예: `{"offsetMs": 302000, "type": "PURCHASED", "productName": "숏 패딩", "amount": 90000}`. 회원·방문자·주문 번호와 채팅 원문은 보내지 않는다
- 실패: 401 로그인하지 않았을 때, 403 소비자일 때, 404 없는 방송이나 남의 방송일 때, 409 `INVALID_STATE` 볼 권한이 있는 방송이 아직 끝나지 않았을 때

| `type` | 뜻 | `productName` | `amount` |
|---|---|---|---|
| `STARTED` | 방송 시작 | null | null |
| `ENTERED` | 첫 입장 | null | null |
| `PRODUCT_CHANGED` | 상품 소개 시작 또는 설명 종료 | 소개할 상품 이름, 설명 종료면 null | null |
| `PURCHASED` | 주문 한 건 | 주문 당시 상품 이름을 쉼표로 연결, 내역이 없으면 null | 주문 총액(원) |
| `CHAT_BLOCKED` | 욕설 채팅 차단 | null | null |
| `ENDED` | 방송 종료. 이유는 위의 `endReason`을 쓴다 | null | null |

- 화면은 `timeline`의 `CHAT_BLOCKED` 건수를 세어 '가린 채팅'에 표시하고(없으면 '기록 없음'), AI 답변과 위험 발언은 기록을 연결할 때까지 '기록 없음'으로 표시한다

### GET /api/ai-broadcasts/availability : 지금 AI에게 맡길 수 있는지 보기 (R-1001) · 초안
- 누가: 기업
- 성공: 200 `{"open": true, "leadMinutes": 1440, "testing": false}`. `open`은 서버 설정 `AI_BROADCAST_AUTO_START`와 같다. `false`이면 승인해도 방송이 켜지지 않으므로 화면은 'AI에게 맡기기'를 보이지 않는다
- 화면에서만 막는다. `false`여도 아래의 맡기기 요청은 받는다
- `testing`이 `true`이면 화면은 맡긴 기업에게 방송 화면의 '테스트' 탭을 보인다. `open`이 `true`이고 서버 설정 `AI_BROADCAST_TEST_EVENTS`도 켰을 때다.
- 배포한 서버의 Compose는 `AI_BROADCAST_`로 시작하는 설정을 아직 넘기지 않는다. 그래서 늘 꺼져 있다. 넘기려면 배포 정보의 한도(4KiB)에 남은 자리부터 만들어야 한다
- `leadMinutes`: 맡긴 때부터 시작까지 두어야 하는 분이다. 서버 설정 `AI_BROADCAST_LEAD_TIME`이고 비우지 않으면 24시간이다. 바로 켜 보는 시험에서만 줄인다. 화면과 서버가 모두 막는다
- 실패: 401, 403 기업이 아닐 때

### POST /api/ai-broadcasts : AI에게 방송 맡기기 (R-1001) · 초안
- 누가: 기업
- 헤더: `Idempotency-Key: <UUID>`. 맡기는 화면을 열 때 하나 만들고, 그 화면에서는 몇 번을 다시 눌러도 같은 번호를 쓴다
- 보내는 것: `{"title": "겨울 패딩 모음", "productIds": [2, 1], "startsAt": "2027-01-12T11:00:00Z"}`. 상품은 1~50개, 제목은 100자까지, `startsAt`은 지금부터 24시간(`leadMinutes`) 뒤에서 1년 안이다. 더 이르면 고를 수 있는 가장 이른 시각을 `message`에 적는다
- 성공: 201 `GET /api/ai-broadcasts/{id}`와 같은 답. 켜고 끄는 사람은 맡긴 기업이다. 이렇게 만든 방송은 `aiHosted`가 참이다
- 실패: 400 `VALIDATION_ERROR` 위의 범위를 벗어나거나 같은 상품이 두 번 있을 때, 401, 403 기업이 아닐 때, 404 자기 상품이 아닐 때, 409 `IDEMPOTENCY_KEY_REUSED` 같은 번호로 다른 내용을 보냈을 때, 409 `BROADCAST_EXISTS` 시작 전인 자기 방송 가운데 제목이 같은 것이 있을 때
- 두 번 눌렀을 때: 방송은 하나만 생기고 같은 답이 온다

### GET /api/ai-broadcasts/{id} : 맡긴 방송과 대본 보기 (R-1003, R-1004) · 초안
- 누가: 맡긴 기업
- 성공: 200 `{"id": 7, "title": "겨울 패딩 모음", "status": "SCHEDULED", "step": "REVIEWING", "startsAt": "...", "startsFrom": "...", "late": false, "questions": [...], "script": {...}, "products": [{"id": 2, "name": "덕다운 롱패딩", "imageUrl": "...", "price": 129000}]}`
- `step`: `READING` AI가 상품을 읽는 중, `ASKING` 기업의 답을 기다림, `WRITING` 대본을 쓰는 중, `REVIEWING` 승인을 기다림, `APPROVED` 시작 시각을 기다림. 화면은 `READING`과 `WRITING`일 때 3초마다 다시 읽는다. `APPROVED`일 때는 1분마다, 시작 시각이 되면 켜질 때까지 3초마다 다시 읽는다. 10분이 지나도 켜지지 않았으면 켜지 못했다고 알리고 그만 읽는다
- `startsFrom`: 고를 수 있는 가장 이른 시작 시각이다. 맡긴 때부터 24시간 뒤이고, 이미 지났으면 지금부터 고른다
- `late`: AI가 답하지 않아 다시 시키고 있으면 `true`. 세 번 실패하면 상품 정보로 채운 기본 질문과 기본 대본이 온다. 다시 시키는 간격은 30초와 2분이다(임시). AI 엔진이 503이면 다시 시키지 않고 바로 기본을 준다
- `questions`: `[{"id": "q1", "productId": 2, "question": "세탁기로 빨 수 있나요?", "answer": null, "savedAt": null}]`. `productId`가 `null`이면 모든 상품에 대한 것이다. `savedAt`이 있으면 전에 적은 답을 가져온 것이고, 그 답을 적은 때다. 앞에 온다. AI가 아직 읽는 중이면 `questions`가 `null`이다
- `script.analysis`: `{"now": [{"say": "...", "source": "...", "url": "..."}], "plan": "...", "order": [2, 1], "worries": ["무겁지 않나"]}`. 요즘 트렌드와 출처, 이렇게 방송하는 까닭, 소개할 순서대로 적은 상품 번호, 손님이 망설일 것이다. `order`에는 방송의 모든 상품이 한 번씩 있다. 열어 볼 곳이 없는 출처는 `url`이 `null`이다. `now`는 AI가 쓴 것이 아니라 백엔드가 세어 AI에게 보낸 `trends`(7장) 그대로이고, 기본 대본에서는 비어 있다
- `script.basic`: 기본 대본이면 `true`
- `script.stories`: `[{"id": "s03", "productId": 2, "topic": "가격", "must": ["price"], "facts": ["p2.price"], "when": ["비싸요 채팅이 왔을 때"], "examples": ["무릎을 덮는 롱패딩인데 {가격}이에요."], "edited": false, "removed": false, "event": null}]`. `when`은 꺼내는 때, `examples`는 말투 예시, `facts`는 근거다. `must`가 있으면 뺄 수 없다. `{가격}`에는 보여 줄 때나 말할 때 그 상품의 가격을 넣는다
- `event`: 방송 중에 이 일이 생기면 알리는 말이다. 언제 끼어들지와 "잠시만요" 같은 앞말은 방송하는 엔진이 정한다. 보통 이야기는 `null`이다. 대본마다 네 가지가 하나씩 있다. 빈칸은 방송하는 엔진이 말하기 직전에 채운다. 빈칸에는 이름이나 숫자만 들어가고 '개', '건', '명'은 문장에 적는다. 다른 빈칸이나 숫자를 적으면 400이다

| `event` | 언제 | 쓸 수 있는 빈칸 |
|---|---|---|
| `SOLD_OUT` | 상품이 다 팔렸을 때 | `{상품}` |
| `LOW_STOCK` | 남은 수량이 적을 때 | `{상품}`, `{남은 수량}` |
| `ORDER_RUSH` | 주문이 한꺼번에 들어올 때 | `{상품}`, `{주문 수}`(1분 사이 들어온 주문) |
| `VIEWERS_UP` | 손님이 한꺼번에 들어올 때 | `{시청자 수}`(30초 사이 들어온 사람) |

- 실패: 401, 403 기업이 아닐 때, 404 다른 기업이 맡긴 방송이거나 사람이 하는 방송일 때

### POST /api/ai-broadcasts/{id}/answers : AI가 물은 것에 답하기 (R-1004) · 초안
- 누가: 맡긴 기업. 한 번 보낸 답은 바꿀 수 없다. 같은 답을 다시 보내면 같은 답이 온다
- 보내는 것: `{"answers": [{"id": "q1", "answer": "손빨래해 주세요"}, {"id": "q2", "answer": null}]}`. 답은 200자까지다. 비운 것은 AI가 모른다고 말한다
- 적은 답은 상품마다 모아 다음 방송에도 쓴다(R-408). 전에 적은 답(`savedAt`이 있는 것)은 보내지 않으면 그대로이고, 다른 글을 보내면 고치고, `null`을 보내면 지운다. 앞에서 맡긴 방송의 답은 바뀌지 않는다
- 성공: 200 위의 답. `step`이 `WRITING`이다
- 실패: 400 `VALIDATION_ERROR` 묻지 않은 번호이거나 너무 길 때, 401, 403, 404, 409 `INVALID_STATE` AI가 아직 묻지 않았거나 이미 다른 답을 보냈을 때

### POST /api/ai-broadcasts/{id}/stories/{storyId} : 이야기 고치기, 빼기, 다시 넣기 (R-1004) · 초안
- 누가: 맡긴 기업. 승인하기 전에만 된다
- 보내는 것: `{"examples": ["..."]}`나 `{"removed": true}`. 예시는 모두 합해 400자까지다
- 성공: 200 위의 답
- 실패: 400 `VALIDATION_ERROR` 예시가 비었거나 너무 길 때, 가격을 숫자로 적었을 때, 꼭 할 말을 빼려고 할 때. 401, 403, 404 없는 이야기, 409 `INVALID_STATE` 승인을 기다리는 때가 아닐 때

### POST /api/ai-broadcasts/{id}/retry : 기본 대본을 버리고 AI에게 다시 쓰게 하기 (R-1003) · 초안
- 누가: 맡긴 기업. 기본 대본을 받았고 아직 승인하지 않았을 때만 된다. 고친 말도 함께 사라진다
- 성공: 200 위의 답. `step`이 `WRITING`이다. 이미 쓰는 중이면 같은 답이 온다
- 실패: 401, 403, 404, 409 `INVALID_STATE` AI가 쓴 대본이거나 이미 승인했을 때

### POST /api/ai-broadcasts/{id}/approval : 대본 승인하기 (R-1004) · 초안
- 누가: 맡긴 기업
- 보내는 것: `{"startsAt": "2027-01-12T11:00:00Z"}`
- 성공: 200 위의 답. `step`이 `APPROVED`이고, 정한 시각에 저절로 켜진다. 켜지기 전에 다시 보내면 시작 시각만 바뀐다
- `startsAt`은 맡긴 때부터 24시간(`leadMinutes`) 뒤이고 아직 지나지 않은 때여야 한다. 맡긴 지 하루가 지났으면 방송을 한 시간만 미룰 수도 있다
- 서버 설정 `AI_BROADCAST_AUTO_START`가 `false`이면 저절로 켜지지 않는다. 서버가 멈춰 10분 넘게 늦었으면 켜지 않는다
- 실패: 400 `VALIDATION_ERROR` 지난 시각이거나, `startsFrom`보다 이르거나, 1년 뒤보다 멀 때, 401, 403, 404, 409 `INVALID_STATE` 대본이 아직 없거나 이미 켜진 방송일 때

### DELETE /api/ai-broadcasts/{id} : 맡긴 방송 취소하기 (R-1001) · 초안
- 누가: 맡긴 기업. 켜지기 전이면 어느 단계에서나 된다
- 성공: 200 `null`. 방송, 물은 것과 답, 대본이 지워지고 되돌릴 수 없다. AI가 쓰던 답이 나중에 와도 버린다
- 실패: 401, 403 기업이 아닐 때, 404 다른 기업이 맡긴 방송이거나 사람이 하는 방송이거나 이미 취소했을 때, 409 `INVALID_STATE` 이미 켜졌거나 영상 통로를 열어 켜는 중일 때
- 두 번 눌렀을 때: 두 번째는 404다. 화면은 취소된 것으로 보고 내 방송으로 돌아간다

### POST /api/ai-broadcasts/{id}/test-events : 방송 중에 일을 일으켜 보기 (R-1005) · 초안, 시험용
- 누가: 맡긴 기업. 서버 설정 `AI_BROADCAST_TEST_EVENTS`를 켰을 때만 된다
- 보내는 것: `{"kind": "ORDER_RUSH", "productId": 2}`. 아래의 수와 말은 모두 임시다

| `kind` | 진행자에게 알리는 것 | `productId` |
|---|---|---|
| `ORDER`, `ORDER_RUSH` | 주문 1건, 5건 | 필요하다 |
| `JOIN_RUSH` | 손님 20명이 들어옴 | 없다 |
| `CHAT_RUSH` | 서로 다른 이름의 물음 5개 | 없다 |
| `DISCOUNT`, `DISCOUNT_END` | 지금 값에서 20% 내린 값, 원래 값 | 필요하다 |

- 성공: 200 `{"questions": [{"nickname": "모카", "text": "이거 집에서 빨아도 돼요?"}], "price": null, "restSeconds": 20}`. `questions`는 `CHAT_RUSH`에서, `price`는 할인에서 알린 값이다
- 다음에 7장의 `beat`를 부를 때 진행자에게만 알린다. 주문, 채팅, 가격의 표와 화면의 값은 바뀌지 않는다. 물음에는 음수 번호를 붙여 진짜 채팅과 섞이지 않게 한다. 그 답(`HOST_REPLY`)은 마지막 채팅 뒤에 놓인다
- 재고는 여기서 하지 않는다. 화면이 `PATCH /api/products/mine/{id}`로 정말 바꾸고, 줄인 만큼 되돌린다
- 실패: 401, 403 기업이 아닐 때, 404 다른 기업이 맡긴 방송이거나 이 방송에서 팔지 않는 상품이거나 시험을 켜지 않은 서버일 때, 409 `INVALID_STATE` 방송 중이 아닐 때, 429 `TOO_MANY_ATTEMPTS` 같은 것을 `restSeconds` 안에 또 눌렀을 때

### POST /api/recruitments : 모집 글 올리기 (R-902) · 됨
- 누가: 기업
- 헤더: `Idempotency-Key: <UUID>`. 모집 글을 적는 화면을 열 때 하나 만들고, 그 화면에서는 몇 번을 다시 눌러도 같은 번호를 쓴다
- 보내는 것: `{"productIds": [2, 1], "broadcastOn": "2027-01-15", "pay": 300000, "description": "직접 입어 보며 차분하게", "applyUntil": "2027-01-10T14:59:00Z"}`
- `productIds`의 순서가 소개할 순서이고 1~50개다. `broadcastOn`은 방송할 한국 날짜이고 오늘부터 1년 안이다. `pay`는 방송 한 번의 보수이고 1원~1억 원이다. `description`은 원하는 방송 모습이고 1,000자까지다. `applyUntil`은 지원을 받는 마지막 시각이고, 지금보다 뒤이면서 방송하는 날이 끝나기 전이다
- 성공: 201 `GET /api/recruitments`의 글 하나와 같은 답
- 실패: 400 `VALIDATION_ERROR` 빈 칸이거나 위의 범위를 벗어날 때, 같은 상품 두 번. 401, 403 기업이 아닐 때, 404 자기 상품이 아닐 때, 409 `IDEMPOTENCY_KEY_REUSED` 이미 올라간 뒤에 같은 번호로 다른 내용을 보냈을 때
- 두 번 눌렀을 때: 글은 하나만 생기고 같은 답이 온다. 그사이 마감됐으면 `open`만 다르다

### GET /api/recruitments?before=번호 : 모집 중인 글 목록 (R-902, R-903) · 됨
- 모집 글의 `products`에는 현재 공개 중인 상품만 담는다. 모두 중지되면 빈 배열이다. 등록 요청을 다시 보낼 때는 처음 등록한 상품 번호와 순서로 비교한다.
- 누가: 쇼호스트
- 보내는 것: `before`는 이어서 읽을 때만 보낸다. 앞 답의 `nextBefore`를 그대로 넣는다
- 성공: 200
```json
{
  "recruitments": [
    {"id": 3, "companyNickname": "포근상점", "broadcastOn": "2027-01-15", "pay": 300000,
     "description": "직접 입어 보며 차분하게", "applyUntil": "2027-01-10T14:59:00Z", "open": true, "application": null,
     "products": [{"id": 2, "name": "패딩", "imageUrl": "...", "price": 90000}]}
  ],
  "nextBefore": null
}
```
- 최근에 올린 글부터 30개씩 온다. 마감된 글은 나오지 않는다. 더 없으면 `nextBefore`가 `null`이다
- `open`은 모집 중인지다. 기업이 직접 마감했거나 `applyUntil`이 지나면 `false`다
- `application`은 이 글을 읽는 쇼호스트의 지원이다. 지원했으면 `{"message": "겨울옷 방송을 해 봤어요", "appliedAt": "..."}`, 아니면 `null`이다. 기업에게는 늘 `null`이다
- 실패: 400 `before`가 숫자가 아닐 때, 401, 403 쇼호스트가 아닐 때

### GET /api/recruitments/mine : 내가 올린 모집 글 (R-902) · 됨
- 누가: 기업. 자기 글만 온다
- 성공: 200 위 `recruitments`와 같은 모양의 목록. 마감된 글도 나오고, 최근에 올린 글이 앞에 온다
- 실패: 401, 403 기업이 아닐 때

### GET /api/recruitments/{id} : 모집 글 하나 (R-902, R-903) · 됨
- 누가: 쇼호스트와 그 글을 올린 기업. 마감된 글도 열린다
- 성공: 200 목록의 글 하나와 같은 답
- 실패: 400 `id`가 숫자가 아닐 때, 401, 403 소비자나 운영자일 때, 404 없는 글이거나 다른 기업의 글일 때. 둘을 똑같이 답한다

### POST /api/recruitments/{id}/close : 모집 마감하기 (R-902) · 됨
- 누가: 그 글을 올린 기업
- 성공: 200 글 하나와 같은 답. `open`이 `false`다. 되돌릴 수 없다. 지원한 쇼호스트에게 알림이 간다
- 실패: 401, 403 기업이 아닐 때, 404 없는 글이거나 다른 기업의 글일 때
- 두 번 눌렀을 때: 처음 마감한 때가 그대로 남고 같은 답이 온다. 시각이 지나 이미 마감된 글도 같은 답이 온다

### POST /api/recruitments/{id}/applications : 지원하기 (R-903) · 됨
- 누가: 쇼호스트
- 보내는 것: `{"message": "겨울옷 방송을 해 봤어요"}`. 500자까지다. 비우거나 보내지 않아도 된다
- 성공: 201 글 하나와 같은 답. `application`에 방금 한 지원이 있다. 취소할 수 없다
- 실패: 400 `VALIDATION_ERROR` 한마디가 너무 길 때, 401, 403 쇼호스트가 아닐 때, 404 없는 글일 때, 409 `RECRUITMENT_CLOSED` 마감된 글일 때, 409 `ALREADY_APPLIED` 이미 지원한 글에 다른 한마디를 보냈을 때
- 두 번 눌렀을 때: 지원은 하나만 생기고 같은 답이 온다. 그사이 마감됐으면 `open`만 다르다

### GET /api/recruitments/{id}/applications : 지원한 쇼호스트 (R-903) · 됨
- 누가: 그 글을 올린 기업
- 성공: 200 `[{"showhostId": 1, "nickname": "수아", "message": "겨울옷 방송을 해 봤어요", "appliedAt": "..."}]`. 먼저 지원한 사람이 앞에 온다. 한마디를 적지 않았으면 `message`가 `null`이다. 지난 방송 실적은 오지 않는다(결정 #309)
- 실패: 400 `id`가 숫자가 아닐 때, 401, 403 기업이 아닐 때, 404 없는 글이거나 다른 기업의 글일 때

### GET /api/recruitments/applied : 내가 지원한 글 (R-903) · 됨
- 누가: 쇼호스트. 자기가 지원한 글만 온다
- 성공: 200 위 `recruitments`와 같은 모양의 목록. 마감된 글도 나오고, 최근에 지원한 글이 앞에 온다
- 실패: 401, 403 쇼호스트가 아닐 때

## 5. 상품, 찾기, 주문

### 판매자 음성 초안 (#486)

- `GET /api/seller/inquiries/voice?inquiryId=12`는 기업에 `{enabled}`를 준다. 기능이 켜져 있고 해당 기업의 미답변 공개 라이브 질문이며 연결된 방송이 진행 중인 경우에만 참이다. 번호가 없거나 사용할 수 없으면 직접 입력만 보인다.
- `POST /api/seller/inquiries/{id}/voice`는 위의 같은 조건을 서버에서 다시 확인한다. 본문은 `application/octet-stream`으로 16 kHz, 한 채널, 16비트 부호 있는 리틀 엔디언 PCM을 보낸다. 0.1초씩 최대 30초다. 응답 데이터는 `{draft}` 한 칸이다. 자동으로 답을 보내지 않는다.
- 잘못된 소리는 400, 비로그인 401, 다른 역할 403, 일반 문의·남의 문의·이미 답한 문의·종료한 방송 404, 한도 소진 429, 기능 중지·처리 실패 503이다. 실패해도 직접 작성한 내용은 남는다.
- 백엔드만 AI 엔진의 `POST /internal/inquiry-voice`로 같은 녹음을 보낸다. 별도의 Bearer 토큰과 두 서버에서 일치하는 처리 모드를 확인한다. 응답은 `{draft}`다. 구매자의 글이나 번호를 보내지 않는다.

### 공식 상품 Q&A (#486)

- `GET /api/products/{productId}/qas`는 누구나 공개 상품에 대해 읽는다. `[{id,question,answer,updatedAt,revision}]`을 최근에 고친 순으로 받는다. 등록 직후에는 수정 시각이 등록 시각과 같다.
- `POST /api/seller/inquiries/{id}/qa`는 해당 기업이 답한 문의에서 별도로 검토한 `{question,answer,confirmed:true}`를 받는다. 질문 1~200자, 답 1~500자다. 성공하면 등록한 한 건을 받는다. 비공개 질문·답변 복사, 개인정보, 확인 누락은 400, 같은 질문은 409다.
- `PUT /api/seller/products/{productId}/qas/{id}`에는 위 문안과 확인에 더해 `revision`을 보낸다. 성공하면 새 판을 돌려준다. `DELETE`는 같은 주소에 `?revision=번호`를 보낸다. 성공하면 데이터는 null이다.
- 변경은 기업만 한다. 비로그인은 401, 다른 역할은 403, 남의 상품과 없는 자료는 404, 판 번호가 바뀌었으면 409다.

### 구매 전 상품 문의 (#354, #374)

상품 상세 목록에는 PRODUCT만 포함한다. 내 문의와 판매자 목록은 출처 `source`와 라이브일 때 `broadcastId`를 함께 받는다. `GET /api/seller/inquiries?broadcastId=42`는 해당 방송의 공개 라이브 질문만 조회한다. 라이브 개인 AI에서 판매자에게 공개 전달할 때만 문의 요청에 `broadcastId`를 추가한다. 비공개와 방송 번호를 함께 보내면 거절한다.

질문은 1~200자, 답은 1~500자다. 이름과 연락처는 적지 않는다. 목록은 30건까지 `{items, nextCursor}`로 온다. 다음 쪽은 같은 조건에 `cursor`로 이어 읽고 마지막은 `null`이다. 대기 중인 판매자 목록은 오래된 것부터, 나머지는 새 문의부터 읽는다.

| 주소 | 누가 무엇을 주고받나 |
|---|---|
| `GET /api/products/{productId}/inquiries` | 누구나. 공개 상품만 보인다. 남의 비공개 글은 `{"hidden":true}`만 온다. 상품 소유 기업과 작성자는 본문을 읽는다. `publicOnly=true`면 로그인했어도 비공개 본문을 주지 않는다 |
| `POST /api/products/{productId}/inquiries` | 소비자. `{requestId,optionId,question,isPublic}`를 보내면 `{id}`를 받는다. 요청 번호는 UUID, 옵션은 없으면 null, 공개는 기본 거짓이다. 같은 번호에 다른 내용은 409다 |
| `GET /api/inquiries`, `GET /api/inquiries/{id}` | 소비자. 본인 목록 또는 알림에서 연 본인 글 한 건이다 |
| `GET /api/seller/inquiries?answered=false` | 기업. 자기 상품의 답변 대기 목록이다. 완료 목록은 true로 읽는다 |
| `POST /api/seller/inquiries/answers` | 기업. `{inquiryIds,answer}`로 본인 상품에 한 번 답한다. 1~30건을 고른다. 여럿이면 같은 상품·옵션의 공개 문의만 가능하다. 성공하면 데이터는 null이다 |

- 읽을 수 있는 한 건은 `{hidden:false,id,productId,productName,optionId,color,size,isPublic,question,createdAt,answer,answeredAt}`이다. 옵션과 답변이 없으면 해당 칸은 null이다. 회원 번호를 주지 않는다.
- 잘못된 글이나 묶음은 400, 비로그인은 401, 다른 역할은 403, 내 것이 아니거나 없는 대상은 404, 이미 처리한 건은 409다. 묶음 중 하나라도 실패하면 전부 저장하지 않는다.

### GET /api/products?sort=PRICE_LOW&minPrice=10000&maxPrice=30000&category=패션&kindId=번호&before=자리 : 둘러볼 상품 목록 (R-105, R-110, R-113) · 됨
- 누가: 누구나
- 보내는 것: 모두 보내지 않아도 된다. `category`는 카테고리 이름, `kindId`는 종류 번호이고, 보내지 않으면 거르지 않는다. `minPrice`와 `maxPrice`는 그 값도 들어간다. `before`는 이어서 읽을 때만 보내고, 앞 답의 `nextBefore`를 그대로 넣는다. 이어서 읽을 때도 나머지를 같은 값으로 함께 보낸다

| `sort` | 순서 |
|---|---|
| `NEWEST` (보내지 않을 때) | 최근에 올린 상품부터 |
| `TRENDING` | 최근 7일(임시) 동안 산 사람이 많은 상품부터 |
| `POPULAR` | 지금까지 산 사람이 많은 상품부터 |
| `PRICE_LOW`, `PRICE_HIGH` | 가격이 낮은, 높은 상품부터 |

- 성공: 200
```json
{
  "products": [{"id": 2, "name": "패딩", "imageUrl": "...", "price": 90000, "companyNickname": "겨울옷집",
                "soldOut": false, "broadcastId": 1}],
  "nextBefore": "90000-2"
}
```
- 30개씩 온다. 더 없으면 `nextBefore`가 `null`이다. 순서마다 모양이 다른 글자이니 풀어 보지 않고 그대로 돌려보낸다
- 산 사람 수나 가격이 같으면 최근에 올린 상품이 먼저다. 한 사람은 몇 번 사도 한 번으로 세고, 산 것을 모두 취소했으면 세지 않는다. 아무도 사지 않은 상품은 뒤에 최근 것부터 온다
- 이어 읽는 사이에 팔리거나 가격이 바뀐 상품은 자리가 옮겨져 두 번 오거나 빠질 수 있다. 두 번 온 것은 화면이 지운다
- `soldOut`은 모든 옵션의 재고가 없다는 뜻이다. 품절이어도 목록에 나오고 자리도 그대로다
- `broadcastId`는 그 상품이 나오는 방송 중인 방송이다. 여럿이면 가장 최근에 켠 것이고, 없으면 `null`이다
- 종류를 적지 않은 상품은 카테고리와 종류를 거르지 않을 때만 나온다. 없는 카테고리이거나 `category`에 들지 않는 `kindId`이면 빈 목록이다
- 실패: 400 `sort`가 표에 없는 말일 때, `minPrice`나 `maxPrice`, `kindId`가 숫자가 아닐 때, `before`가 `nextBefore`의 모양이 아닐 때

### GET /api/products/kinds : 상품이 있는 종류 (R-110) · 됨
- 누가: 누구나
- 성공: 200 `[{"id": 1, "category": "패션", "domain": "의류", "name": "패딩"}]`. 분야와 이름 순서다
- `category`는 손님에게 보이는 카테고리다. 의류, 신발, 가방·잡화를 '패션' 하나로 묶고 나머지는 `domain`과 같다
- 상품이 하나도 없는 종류는 오지 않는다. 품절된 상품도 있는 것으로 센다

### GET /api/products/{id} : 상품 상세 (R-106, R-204) · 됨
- 누가: 누구나
- 성공: 200
```json
{
  "id": 2, "name": "설향 딸기 500g", "imageUrl": "...", "extraImageUrls": ["..."], "price": 12900,
  "companyId": 3, "companyNickname": "딸기밭", "soldOut": false,
  "origin": {"label": "원산지", "value": "국산(충남 논산)"},
  "description": "아침에 따서 그날 보내요.",
  "features": [{"label": "품종", "value": "설향"}, {"label": "담긴 양", "value": "500g"}],
  "notices": [{"label": "원산지", "value": "국산(충남 논산)"}, {"label": "수입 신고", "value": "수입품이 아니에요"}],
  "options": [{"id": 2, "color": null, "size": null, "stock": 5}],
  "broadcasts": [{"id": 1, "title": "딸기 방송", "hostNickname": "수아"}]
}
```
- `extraImageUrls`는 대표 사진(`imageUrl`) 다음에 보일 사진이고 최대 아홉 장이다
- 공개 상품 상세에는 3D 주소를 보내지 않는다.
- `features`는 파는 색과 크기, 소재, 치수처럼 손님이 고르기 전에 찾는 것이고, `notices`는 그 밖에 법으로 알려야 하는 것이다. 이름과 값이 그대로 보일 말로 온다. 올릴 때 물은 순서대로이고, 적지 않은 것은 빠진다. 질문표가 바뀌어 지금은 묻지 않는 것도 적은 대로 `features`의 끝에 온다
- `origin`은 이름 곁에 보일 원산지다. 농수축산물은 `value`에 원산지가 온다. 가공식품과 건강기능식품은 원재료마다 달라 `value`가 `null`이고, 어느 칸에 적었는지만 `label`로 알려 준다. 그 밖의 상품이면 `origin`이 `null`이다
- `description`은 기업이 적지 않았으면 `null`이다
- `options`는 담거나 살 때 보내는 번호, 색과 크기, 남은 수량이다. 기업이 적은 순서대로 온다. 나누지 않고 파는 상품이면 하나뿐이고 `color`와 `size`가 `null`이다
- `broadcasts`는 이 상품이 나오는 방송 중인 방송이고, 최근에 켠 것이 앞에 온다. 없으면 빈 목록이다. 예정된 방송과 끝난 방송은 오지 않는다
- 실패: 400 `id`가 숫자가 아닐 때, 404 `NOT_FOUND` 없는 상품

### GET /api/product-qa : 상품 질문 사용 여부 (R-401) · 됨
- 누구나. 요청값 없음. 성공 200의 `data`는 불리언이다. 백엔드에서 기능을 켜고 내부 주소와 인증값을 설정했는지 알려 준다. 모델을 호출하거나 가용성을 시험하지 않는다.

### POST /api/products/{id}/questions : 등록 상품에 묻기 (R-401, R-403, R-405) · 됨
- 공식 문답을 선택하면 해당 항목에만 `verifiedAt`(판매자가 마지막으로 확인한 시각)을 더한다. `label`은 공개 질문, `value`는 확인한 답이다. 판매자에게 문의하려면 별도 [문의 전송](#구매-전-상품-문의-354-374)을 거친다.
- 로그인한 회원. 본문은 `{"question":"세탁 방법은?"}`이다. 글자나 숫자를 포함해 1~200자로 쓴다. 요청마다 질문 한 개와 해당 상품만 본다.
- 성공 200의 `data` 예시는 `{"facts":[{"label":"관리 방법","value":"찬물 손세탁"}]}`이다. 등록된 항목을 최대 세 개 돌려준다. 근거가 부족하거나 모순되면 `{"facts":[]}`이다. 서버는 질문과 답을 저장하거나 방송에 전송하지 않는다.
- 실패 400은 질문 형식 오류나 감지한 개인정보, 401은 로그인 필요, 403은 요청 위조 방지 실패, 404는 없는 상품이다. 429는 회원별 횟수 제한, 503은 꺼짐·한도 소진·시간 초과·응답 검증 실패 등이다. [제한과 호출 순서](architecture.md#3-11-상품-하나에-대해-개인적으로-묻는다)를 따른다.

### GET /api/products/mine : 내가 올린 상품 목록 (R-801) · 됨
- 모델을 등록한 기업은 해당 상품에 한해 방송 준비용 `modelUrl`을 받는다. 상품 등록 응답에도 같은 필드가 온다.
- 누가: 기업
- 성공: 200 `[{"id": 2, "name": "패딩", "imageUrl": "...", "price": 90000, "stock": 5}]`. 최근에 올린 상품이 앞에 온다. `stock`은 모든 옵션의 재고를 더한 것이다
- 실패: 401, 403 기업이 아닐 때

### GET /api/products/mine/{id} : 올린 상품에서 바꿀 수 있는 것 (R-822) · 됨
- 누가: 그 상품을 올린 기업
- 성공: 200 `{"id": 2, "name": "패딩", "price": 90000, "priceLocked": false, "options": [{"id": 12, "color": "검은색", "size": "M", "stock": 10}]}`
- `priceLocked`가 `true`이면 방송에서 팔고 있어 지금은 가격을 바꿀 수 없다. 방송 중일 때와, 끝난 뒤에도 그 방송에서 살 수 있는 5분 동안이다
- `options`는 적은 순서대로다. 색과 크기로 나누지 않은 상품은 `color`와 `size`가 `null`인 것 하나다
- 실패: 401, 403 기업이 아닐 때, 404 `NOT_FOUND` 없거나 다른 기업의 상품

### PATCH /api/products/mine/{id} : 올린 상품의 가격과 재고 바꾸기 (R-822) · 됨
- 누가: 그 상품을 올린 기업
- 보내는 것: `Idempotency-Key` 헤더와 아래 내용. 바꿀 것만 담는다. `from`은 바꾸기 전에 화면에 보이던 값, `to`는 기업이 적은 값이다. 둘이 같으면 보내지 않은 것으로 본다
```json
{"price": {"from": 90000, "to": 85000}, "stocks": [{"optionId": 12, "from": 10, "to": 15}]}
```
- 가격은 100원부터 1,000만 원, 재고는 0개부터 10만 개까지다
- 재고는 적은 값을 그대로 넣지 않고 늘리거나 줄인 만큼만 바꾼다. 위에서 그사이 3개가 팔렸으면 15개가 아니라 12개가 된다. 0보다 작아지지 않고, `to`가 0이면 늘 0이 된다. 화면은 적은 값이 아니라 답에 온 재고를 보여 준다
- 성공: 200, 바뀐 뒤의 `GET /api/products/mine/{id}`와 같은 답. 이 상품을 팔고 있는 방송(방송 중과 끝난 뒤 5분)에는 2초 안에 `STOCK_CHANGED`(6장)도 나간다
- 실패: 하나라도 실패하면 아무것도 바뀌지 않는다
  - 400 `VALIDATION_ERROR` 바꿀 것이 없거나 범위를 벗어났을 때, 같은 옵션을 두 번 담았을 때
  - 401, 403 기업이 아닐 때, 404 `NOT_FOUND` 없거나 다른 기업의 상품일 때, 그 상품에 없는 옵션일 때
  - 409 `INVALID_STATE` 방송에서 팔고 있는데 가격을 바꾸려 할 때. 재고만 보내면 된다
  - 409 `PRICE_CHANGED` 다른 창에서 가격을 먼저 바꿨을 때. 다시 읽어 보여 준다
- 두 번 눌렀을 때: 한 번만 바뀌고 지금 값이 온다. 같은 번호로 다른 것을 보내면 409 `IDEMPOTENCY_KEY_REUSED`다
- 이름, 사진, 설명, 색과 크기, 상품 정보, 태그를 고치는 주소는 없다 (결정 [#380](adr.md#4-3-데이터와-주문))

### GET /api/products/choices : 상품을 올릴 때 고를 종류와 색 (R-801) · 됨
- 누가: 기업
- 성공: 200 `{"kinds": [{"id": 1, "domain": "의류", "name": "패딩", "words": ["다운재킷", "롱패딩", "패딩"]}], "colors": ["검은색", "회색"]}`. 종류는 분야와 이름 순서다. `colors`는 눌러 고를 색이고, 없는 색은 직접 적는다. `words`는 손님이 그 종류를 찾을 때 쓰는 말이라, 기업도 그 말로 종류를 찾는다
- 실패: 401, 403 기업이 아닐 때

### GET /api/products/form?kindId=번호 : 고른 종류에 더 묻는 것 (R-801) · 됨

- `automaticApproval`은 이 종류가 자동 공개 후보인지를 나타낸다. 꺼져 있으면 운영자가 확인한다. 실제 공개 여부는 검수 결과에 따른다.
- 누가: 기업
- 보내는 것: 종류의 번호. 목록에 없는 상품이면 보내지 않고, 그때는 어느 상품에나 묻는 것이 온다
- 성공: 200 `{"name": "겉옷", "basis": "상품정보제공고시(의류)", "color": {"key": "color", "label": "색상", "type": "COLOR", "required": true, "options": [], "units": [], "none": null, "hint": null}, "sizes": ["XS", "S", "M"], "features": [{"key": "weight", "label": "무게", "type": "NUMBER", "required": false, "options": [], "units": ["g", "kg"], "none": null, "hint": null}], "notices": [{"key": "madeOn", "label": "제조연월", "type": "TEXT", "required": true, "options": [], "units": [], "none": null, "hint": "예: 2026년 9월"}]}`
- `notices`는 법으로 알려야 하는 것이라 모두 적어야 올라가고, `features`는 비워도 된다. 화면은 온 순서대로 칸을 그린다
- `type`은 `TEXT`(500자까지), `LONG_TEXT`(2,000자까지), `NUMBER`(숫자와 `units` 가운데 하나), `CHOICE`(`options` 가운데 하나)다
- `color`가 있으면 색으로 나눠 팔 수 있는 종류이고, `required`면 색을 하나는 골라야 한다. `sizes`가 있으면 크기로 나눠 팔 수 있는 종류이고, 눌러 고를 크기가 들어 있다. 여기에 없는 크기도 적을 수 있어 빈 목록일 때도 있다. 나누지 않는 종류면 `null`이다
- `none`이 있으면 적을 것이 없다고 고를 수 있다. 화면에는 그 말을 보이고, 고르면 `"해당 없음"`을 보낸다. `none`이 없는 것에 `"해당 없음"`을 보내면 400이다. 그래서 카시트는 KC 인증번호 없이 올라가지 않는다
- 묻는 것은 `backend/src/main/resources/product/questions.yml`에 있다. 법이 바뀌거나 종류가 늘면 이 파일만 고친다
- 실패: 401, 403 기업이 아닐 때

### GET /api/products/popular-tags?kindId=번호 : 그 종류에 자주 쓰는 태그 (R-827) · 됨
- 누가: 기업. 종류를 고르면 바로 부른다
- 성공: 200 `["편한", "대형", "가죽"]`. 열 개까지이고, 권할 것이 없거나 없는 종류이면 빈 목록이다
- 그 종류에 최근에 올라온 상품 2,000개에 단 태그를 세어, 쓰는 기업이 많은 것부터 온다. 같은 뜻의 말('차박', '캠핑')은 '캠핑용' 하나로 묶어 센다
- 사전에 있는 태그만 온다. 한 기업이 지어낸 말은 기업 세 곳이 써서 사전에 오른 뒤에 나온다. 분야에 맞지 않는 태그('매운' 신발)와, 인증이나 기준을 맞춰야 쓸 수 있는 '유기농'과 '저칼로리'도 오지 않는다. 사전에서 이름을 끈 태그는 바로 빠진다
- 열 개가 안 되면 `backend/src/main/resources/product/tags-by-kind.yml`에 종류마다 적어 둔 태그로 채운다
- 실패: 400 `kindId`가 없거나 숫자가 아닐 때, 401, 403 기업이 아닐 때

### POST /api/products/tag-suggestions : 적은 글에서 태그 찾기 (R-827) · 됨
- 누가: 기업. 상품을 올리기 전에 부른다. 저장하는 것이 없어 몇 번 불러도 된다
- 보내는 것: `{"name": "클래식 토트백", "material": "겉감 소가죽", "sizeGuide": null, "kindId": 1, "tags": ["검정"]}`. 지금까지 적은 것만 보내면 되고 모두 비워도 된다. 관리 방법은 상품의 성질이 아니라서 받지 않는다
- 성공: 200 `{"tags": [{"tag": "가죽", "evidence": "겉감 소가죽"}], "kindInName": null}`. 세 개까지 오고, 찾은 것이 없으면 빈 목록이다
- `evidence`는 상품 글에서 근거가 된 부분이다. 아니라고 적은 것("방수 불가")은 오지 않고, '아이용', '강아지용', '고양이용'은 이름에 적혀 있을 때만 온다
- 이미 `tags`에 단 것은 뜻이 같은 말로 달았어도 오지 않는다. 고른 종류의 분야에 맞지 않는 태그('저칼로리' 신발)도 오지 않는다
- `kindInName`은 이름이 고른 종류와 다르게 읽힐 때 그 종류의 이름이다("롱 패딩"에 가방을 골랐으면 `"패딩"`). 잘못 읽을 수 있어서 화면은 알려 주기만 하고 막지 않는다
- 실패: 400 `VALIDATION_ERROR` 글이 너무 길 때, 태그가 11개 이상이거나 하나가 20자를 넘을 때. 401, 403 기업이 아닐 때

### POST /api/products/model-preview : 3D 미리보기 만들기 (R-1002) · 초안
- 시간 제한은 AI 엔진 응답 대기 180초, 로컬 프록시 195초, 브라우저 210초다. 실패하거나 취소하면 모델 없이 사진으로 등록할 수 있다.
- 누가: 상품을 올릴 수 있는 기업
- 보내는 것: `multipart/form-data`의 `images`로 JPEG 세 장(정면, 측면, 후면) 또는 네 장(정면, 후면, 왼쪽, 오른쪽)을 해당 순서로 보낸다. 한 장에 1 MiB까지다. 방송 준비는 `?silhouette=true`로 윤곽 복원을 선택한다. 생략하면 기존 상품 등록 방식이다.
- 성공: 200 `{"model":"<Base64로 표현한 GLB>"}`. 상품과 파일을 저장하지 않는다. GLB는 3D 형상과 색이 들어 있는 파일이다
- 실패: 400 `VALIDATION_ERROR` 사진 수, 크기나 형식이 맞지 않을 때. 401, 403 기업이 아닐 때. 503 `MODEL_UNAVAILABLE` AI가 꺼져 있거나 바쁘거나 결과를 얻지 못했을 때. 모두 사진만으로 등록할 수 있다

### PUT /api/products/{id}/model · 기업의 상품 3D 최초 연결 (R-1002)

- 자사 공개 상품에만 `multipart/form-data`의 `model`로 1 MiB 이하의 정점 색상 GLB 파일 하나를 보낸다. 등록 사진이 세 장 이상이어야 한다.
- 검증 후 기존 대표 사진 번호의 3D 파일을 저장하고 등록 표시를 붙인다. 성공과 같은 파일 재요청 모두 200, `data`는 null이다.
- 비로그인 401, 다른 역할 403, 타사·비공개·없는 상품 404, 파일·사진 오류 400, 다른 모델이 먼저 연결됐으면 409. 시청자의 읽기 권한은 그대로다.

### POST /api/products/presenter-voice : 대사 한 줄 읽기 (R-1005, R-1008) · 초안
- 누가: 로그인한 기업
- 보내는 것: `{"text":"이번에는 옆모습을 보여 드릴게요."}`. 앞뒤 공백을 뺀 1~80자 한 줄이다. 줄바꿈과 제어 문자는 받지 않는다
- 성공: 200 `{"audio":"<Base64로 표현한 WAV>"}`. WAV는 음성을 담은 파일이다. 백엔드는 파일 형식과 크기를 확인하고 대사와 파일을 저장하지 않는다
- 실패: 400 `VALIDATION_ERROR` 대사가 잘못됐을 때. 401, 403 기업이 아닐 때. 503 `VOICE_UNAVAILABLE` AI 엔진을 쓸 수 없거나 읽기 제한 시간(20초)을 넘기거나 음성 파일이 잘못됐을 때

### POST /api/products : 상품 올리기 (R-801, R-1002) · 됨
- 누가: 기업
- 헤더: `Idempotency-Key: <UUID>`. 상품 올리기 화면을 열 때 하나 만들고, 그 화면에서는 몇 번을 다시 눌러도 같은 번호를 쓴다
- 검수한 3D가 있으면 `model`에 GLB 파일 하나를 바이너리로 보낸다. 사진 생성 결과는 사진 3장 이상과 최대 1 MiB 파일, V11 Draco 압축본은 사진 1장 이상과 최대 8 MiB 파일을 받는다. 전체 요청은 최대 19 MiB다. 형식이 맞지 않으면 400 `VALIDATION_ERROR`를 반환한다.
- V11 압축본은 Draco 2.2로 압축한 삼각형 메시 하나와 내장 JPEG 색상·재질 및 PNG 법선 이미지 각 한 장을 사용한다. 정점 60만 개, 삼각형 120만 개, 이미지 한 변 2048픽셀까지 받는다. 외부 파일 주소가 들어간 형식은 허용하지 않는다.
- 화면은 사진과 미리보기를 함께 관리한다. 서버는 첨부 파일의 구조와 크기를 검사한다. 그 사진에서 나온 결과인지 따로 증명하지는 않는다
- 보내는 것: `multipart/form-data`. `product`는 JSON `{"name": "패딩", "price": 90000, "options": [{"color": "차콜", "size": "M", "stock": 5}], "description": "등판이 얇아요", "kindId": 1, "tags": ["얇은", "출근용"], "details": {"weight": {"value": 720, "unit": "g"}, "functionProof": "해당 없음"}}`, `images`는 이름이 같은 JPEG 사진 1~10장이다. 첫 장이 대표 사진이다. 한 장은 1MB까지이고, 화면은 고른 사진을 긴 쪽 1200px의 JPEG로 줄여 보낸다
- `details`는 위의 `/form`이 물은 것의 답이고, 이름은 `key`다. `NUMBER`만 숫자와 단위를 묶어 보내고 나머지는 글이다. 살충제의 승인번호와 허가번호처럼 하나는 꼭 있어야 하는 둘을 모두 '해당 없음'으로 보내면 400(`VALIDATION_ERROR`)이다
- `options`는 재고를 따로 두는 색과 크기의 조합이고 1~100개다. 나누지 않고 팔면 `color`와 `size`가 `null`인 하나를 보낸다. 색과 크기는 30자까지 적은 그대로 저장하고, 재고는 0~100,000개다. 0이면 품절로 올라간다
- `price`는 100원부터 1,000만 원까지다
- `description`과 `tags`는 비워도 된다. `kindId`가 없으면 이름과 태그로만 찾아진다. 태그는 10개까지이고, 띄어쓰기와 기호를 없애고 영문을 소문자로 바꾼 것 말고는 적은 그대로 저장한다('Goose Down'은 'goosedown'). '미니'라고 달아도 "소형 가방"으로 찾아진다
- 성공: 201 `GET /api/products/mine`의 상품 하나와 같은 답. 검수 대기는 아래 202를 따른다
- 실패: 400 `VALIDATION_ERROR` 이름, 사진, 가격, 재고나 법으로 알려야 하는 것이 없거나 잘못됐을 때, 그 종류에 묻지 않은 것을 보냈을 때, 재고가 모두 0이거나, 같은 조합이 둘이거나, 색이나 크기가 있는 조합과 없는 조합이 섞였을 때, JPEG가 아니거나 너무 크거나 10장이 넘을 때. 401, 403 기업이 아닐 때, 409 `IDEMPOTENCY_KEY_REUSED` 이미 올라간 뒤에 같은 번호로 다른 내용을 보냈을 때, 503 `IMAGE_UNAVAILABLE` 사진을 저장하지 못했을 때
- 두 번 눌렀을 때: 상품은 하나만 생기고 같은 답이 온다. 사진의 내용이나 순서, 색, 크기, 재고를 바꿔 보냈거나 그사이 팔려 재고가 줄었으면 409다. 같은 번호로 3D 파일을 추가하거나 빼거나 다른 파일로 바꿔 보내도 409다. 실패한 것은 남지 않으므로 고쳐서 같은 번호로 다시 보내도 된다

### 상품 검수 (#403)

- 빈칸을 대신하는 임시 문구나 반복 문자로 채운 상품명·주요 고시값, 전화번호 형식이 없는 상담처는 400 `VALIDATION_ERROR`와 수정할 내용을 준다. 보류 사유는 운영자 응답에만 넣는다.
- `POST /api/products`의 공개 성공은 기존 201이다. 비공개 접수는 202와 `{submissionId, name, status, reason, createdAt}`을 준다. 상태는 PENDING, REJECTED 또는 이전 공개 상품을 중지한 HELD다. 반려나 판매 중지에는 사유가 있다. 같은 번호로 다시 보내면 현재 결과를 준다.
- 검수 이력 없이 중지된 상품은 submissionId가 null이고 productId로 구분한다. 접수 기록 다음에 이어 읽으며 음수 nextBefore는 기존 상품의 위치다.
- `GET /api/products/mine/submissions`는 기업 본인의 대기·반려·판매 중지 내역을 접수 번호 내림차순으로 최대 20건씩 `{submissions, nextBefore}`로 준다. 다음 요청은 `?before=nextBefore`로 해당 번호보다 작은 내역을 받는다. 마지막이면 `nextBefore`는 null이다. 기존 상품 목록에는 공개된 것만 있다.
- 검수 대기와 처리 이력에 [페이지 번호](#운영-콘솔-페이지-번호-조회-469)를 지정해 바로 이동할 수 있다.
- `GET /api/admin/product-submissions`는 운영자에게 대기 중인 신청을 오래된 순으로 최대 50건 준다. 선택값 `after`는 마지막으로 받은 접수 번호이며 이보다 큰 번호부터 읽는다. 판매자 닉네임, 종류, 가격, 옵션, 설명, 태그, 고시 정보, 검사 결과와 사진 수를 포함한다. `GET /api/admin/product-submissions/{id}/images/{index}`는 0부터 세고 대기 중에만 JPEG를 준다.
- `GET /api/admin/product-submissions/history?status=PUBLISHED|AI|HELD|MANUAL|REJECTED`는 운영자에게 모든 공개 상품, 공개된 AI 승인, 판매 중지, 운영자 승인, 반려 중 선택한 상태의 내역을 20건씩 `{items, nextBefore}`로 준다. `before`는 직전 응답의 `nextBefore` 값이며 마지막에는 null이다. 공개 상품은 상품 번호 내림차순으로 상품 번호를, 판매 중지는 최근 중지 순으로 조치 번호를, 나머지는 최초 처리 시각과 접수 번호 내림차순으로 접수 번호를 이어 읽는다. 각 항목에 `id, name, seller, verdict, createdAt, decidedAt, reviewer, reason, productId, lastAction`을 담는다. 최초 결정 이후 조치가 없으면 lastAction은 null이다. 자동 승인에는 운영자 이름이 없고 반려에는 상품 번호가 없다. 검수 신청 없이 등록된 상품의 id, verdict, decidedAt, reviewer는 null이고 createdAt은 상품 등록일이다.
- 대기·이력의 선택값 `q`는 양 끝 공백을 뺀 뒤 최대 100자다. 상품명과 판매자 닉네임 일부 또는 상품·접수 번호 전체로 찾는다. #을 앞에 붙이면 접수 번호로 찾는다. %와 _도 문자로 찾는다.
- `POST /api/admin/product-submissions/{id}`는 `{"decision":"APPROVE"}` 또는 `{"decision":"REJECT","reason":"판매할 상품의 사진을 올려 주세요."}`다. 사유는 반려 때 1~300자다. 성공 200, 입력 오류 400, 미로그인 401, 다른 역할 403, 없는 신청·사진 404, 이미 결정했으면 409다.
- 운영자 전용 `GET /api/admin/products/{id}`, `GET /api/admin/products/{id}/images/{index}`, `GET·POST /api/admin/products/{id}/actions`는 아래 상세·사진·조치와 같고 상품 번호로 요청한다. 정적 사진은 상세의 photoUrls를 쓰고 빈 항목은 운영자 사진 주소로 읽는다.
- `GET /api/admin/product-submissions/{id}/product`는 운영자에게 승인한 상품의 현재 가격·옵션, 사진 수, 고시 정보와 태그를 준다. 사진은 `GET /api/admin/product-submissions/{id}/product/images/{index}`에서 캐시 없이 읽는다. 승인하지 않은 신청에는 404다.
- 운영자 전용 `GET /api/admin/product-submissions/{id}/actions`는 승인 이후 조치를 최근 순으로 20건씩 `{items, nextBefore}`로 준다. 각 항목과 lastAction은 `{id, decision, reviewer, reason, createdAt}`이다. 다음 요청의 `before`에 마지막 조치 번호를 보낸다.
- 운영자 전용 `POST /api/admin/product-submissions/{id}/actions`는 `{"decision":"HOLD","category":"IMAGE_MISMATCH","reason":"사진에 다른 상품이 있습니다.","lastActionId":0}`으로 중지하고 `RESTORE`로 재승인한다. 사유는 두 경우 모두 1~300자, lastActionId는 마지막으로 본 조치 번호(없으면 0)다. 성공 200, 입력 오류 400, 미로그인 401, 다른 역할 403, 없는 신청 404, 승인 전이거나 반려된 신청, 상태·번호가 달라졌다면 409다.
- 중지된 상품은 공개 목록, 검색, 방송 상품, 모집 상품과 장바구니에서 빠진다. 공개 상세와 사진, 기업의 가격·재고 변경은 없는 상품처럼 처리한다. 장바구니, 주문, 방송 예약과 모집을 새로 만들 때도 없는 상품처럼 처리한다. 접수된 주문의 조회·결제·취소는 유지한다.
- 내부 전용 `POST /internal/product-screening`은 별도 Bearer 인증을 쓴다. `{name, kind, description, images, firstImageIndex}`의 사진은 JPEG를 Base64로 담은 1~5장이다. `firstImageIndex`는 0(대표 사진부터) 또는 5(추가 사진만)다. `{verdict, inputTokens, outputTokens}`에서 모든 묶음이 MATCH여야 통과한다.
- `ANIMAL` 생체 거래 의심, `PROHIBITED` 판매 금지 의심, `RESTRICTED` 품목·자격·상태 확인, `QUALITY` 정보 부실 또는 오해 소지, `MISMATCH` 상품 불일치, `UNCERTAIN` 판단 곤란은 운영자에게 보낸다. 자동 검수 꺼짐이나 실패는 백엔드에서 `UNAVAILABLE`로 처리한다.

#### 판매 중지 이의제기 (#476)

- 중지할 때만 `category`를 보낸다. 허위 정보 MISLEADING, 이미지 불일치 IMAGE_MISMATCH, 판매 금지 PROHIBITED, 기타 OTHER 중 하나가 필수다. 기존 조치에 분류가 없으면 미분류다.
- 내 신청 목록의 HELD에는 `holdActionId`와 중지 사유 `reason`, 분류가 있으면 `category`가 온다. 신청 후에는 `holdAppealStatus`(PENDING, KEPT, RESTORED), 결정 후에는 `holdAppealReason`이 붙는다. 재개 후에는 APPROVED로 최근 중지 건의 결과를 보여 준다.
- 기업은 `POST /api/products/mine/holds/{actionId}/appeal`에 multipart로 `appeal` JSON `{"explanation":"같은 상품의 뒷면입니다."}`과 선택한 `images`(JPEG 최대 3장, 각 1MB 이하)를 보낸다. 소명은 1~1,000자이며 공백만 보낼 수 없다. 접수 202, 입력 오류 400, 다른 역할 403, 다른 기업 또는 없는 중지 건 404, 이미 접수했거나 현재 중지 건이 아니면 409다.
- 운영자 조치 이력과 lastAction의 중지 건에 분류와 신청이 있으면 각각 `category`, `appeal: {status, explanation, photoCount, createdAt, reviewer, decidedAt, reason}`을 더한다. 대기 중에는 결정자, 결정 시각과 결정 사유가 null이다. 운영자만 대기 중 `GET /api/admin/product-holds/{actionId}/images/{index}`로 증빙을 0부터 캐시 없이 읽는다. 결정 후에는 404다.
- 운영자는 같은 조치 API로 현재 중지 번호 `lastActionId`와 결정 사유(1~300자), `decision`에 LIFT(재승인) 또는 KEEP(중지 유지)을 보낸다. 대기 중 일반 RESTORE 요청과 이미 결정한 신청의 재처리는 409다.

#### 등록 반려 이의제기와 재심사 (#470)

- 기업은 기존 `POST /api/products`의 product에 `"appeal":{"originalId":17,"explanation":"수신기는 키보드 뒷면에 있습니다."}`를 추가하고 상품 정보와 사진을 다시 보낸다. 원본 번호와 소명(공백 제외 내용 필수, 최대 1,000자)도 재전송 비교에 쓴다. 자동 판정에 보내지 않고 202로 비공개 접수한다. 다른 기업 또는 없는 원본은 404, 최초 반려가 아니거나 이미 다른 요청으로 접수했으면 409, 입력 오류는 400이다.
- 내 신청 목록은 원본과 재심사를 한 줄로 묶어 새 접수 번호 순서로 보여 준다. 재심사에는 `originalId, originalReason`이 붙는다. 승인 후에도 APPROVED와 `approvalReason`을 표시한다. 재반려 때는 REJECTED와 `reason`을 준다. 판매 중지 때는 HELD와 중지 사유를 우선한다.
- 운영자 대기 목록에만 `appeal: {originalId, originalName, originalReason, explanation}`을 추가한다. 재심사는 UNCERTAIN으로 대기한다. 기존 결정 요청의 `reason`은 재심사 승인과 반려 모두 1~300자 필수다. 운영자 처리 이력에는 원본 번호 `originalId`와 승인한 경우 `approvalReason`을 추가한다.

### GET /api/products/images/{id} : 상품 사진 보기 (R-801) · 됨
- 누가: 누구나. 상품의 `imageUrl`이 이 주소다
- 대표 사진 주소의 `?model=1`은 3D 등록 표시다. 그 주소는 원래 사진을 반환한다.
- `?format=glb`만 붙인 요청은 해당 상품의 소유 기업만 쓸 수 있다. 시청자는 같은 사진 경로에 `?format=glb&broadcastId={방송 번호}`를 붙인다. 해당 상품을 담은 라이브 중인 AI 방송일 때만 비로그인 시청자도 받을 수 있다.
- 판매 중지된 상품은 기업과 라이브 시청자 모두 3D를 받을 수 없다.
- 모델은 200 `model/gltf-binary`와 `Cache-Control: no-store`로 전송한다. 파일이 없거나 조건이 맞지 않으면 404를 반환한다.
- 성공: 200 JPEG 사진. 봉투에 담지 않는다. 브라우저는 매번 공개 여부를 재확인한다. 공개 중이며 ETag가 같으면 304, 판매 중지 후에는 404다
- 실패: 404 `NOT_FOUND`, 503 `IMAGE_UNAVAILABLE`

### GET /api/search?q=문장 : 문장으로 찾기 (R-101, R-103, R-104, R-106) · 됨
- 누가: 누구나
- 보내는 것: `q`에 찾는 문장. 100자까지. 이어서 볼 때는 같은 문장에 `after`로 앞 답의 `next`를 그대로 보낸다
- 성공: 200
```json
{
  "id": "<UUID>", "match": "EXACT", "ignored": null, "missing": null,
  "live": {
    "broadcastId": 1, "title": "겨울 방송", "hostNickname": "수아", "playbackUrl": "https://....m3u8",
    "product": {"id": 2, "name": "패딩", "imageUrl": "...", "price": 90000, "soldOut": false,
                "similar": false, "opposite": false, "reason": "얇은 검은색 패딩이에요.", "broadcastId": 1}
  },
  "products": [{"id": 2, "name": "패딩", "imageUrl": "...", "price": 90000, "soldOut": false,
                "similar": false, "opposite": false, "reason": "얇은 검은색 패딩이에요.", "broadcastId": 1}],
  "next": "0-0-0-1-0-2"
}
```
- `match`는 `EXACT`(맞는 것이 있음), `SIMILAR`(똑같은 것은 없어 비슷한 것), `NONE`(없음) 가운데 하나다. `SIMILAR`이면 화면이 비슷한 것이라고 먼저 알린다
- `live`는 크게 틀 방송이다. 방송 중이고, 종류가 맞고, 품절이 아니고, 태그를 말했으면 그중 하나는 맞고, 찾는 것과 반대가 아닐 때만 온다. '딸기'처럼 종류의 일부를 찾으면 상품의 이름이나 태그에 그 말이 있어야 한다. "노트북 가방"의 노트북처럼 찾는 것 바로 앞에 붙은 다른 종류의 말도 그렇다. 아니면 `null`이다. 영상 없이 켠 방송이면 `playbackUrl`이 `null`이다
- `ignored`는 알아듣지 못해 빼고 찾은 말을 알리는 글이다. "생활 패딩"이면 "'생활'은 알아듣지 못해서 패딩으로 찾았어요."다. 종류 앞에서 꾸미는 말일 때만 빼고, 그 종류의 상품 이름에 있는 말이면 빼지 않고 찾는다. "가방끈"처럼 종류 뒤에 붙은 말, 빼 달라는 말, 그 종류에 없는 크기를 모르면 `match`가 `SIMILAR`이고 방송을 주지 않는다
- `missing`은 찾는 것이 하나도 없어 같은 종류의 다른 것을 준다고 알리는 글이다. "롱코트는 지금 없어요. 다른 코트를 보여드릴게요." 그 종류의 상품이 하나도 없으면 이름에 그 말이 있는 다른 종류를 `SIMILAR`로 주고, 이때는 `null`이다
- `products`는 한 번에 20개까지고, 더 있으면 `next`가 온다. `next`는 읽지 않고 그대로 돌려보낸다. 더 없으면 `null`이다. 이어서 볼 때는 `id`와 `live`가 `null`이고 기록도 남기지 않는다. `next`에는 처음에 어떻게 찾았는지도 들어 있어, 남은 상품이 사라져도 앞에서 본 것이 비슷한 상품으로 또 오지 않는다. 보는 사이에 새 상품이 올라와도 밀리지 않지만, 방송이 켜지거나 품절된 상품은 자리가 바뀌어 한 번 더 올 수 있다
- 순서는 모두 맞고 재고가 있는 상품(방송 중인 것 먼저), 모두 맞지만 품절인 상품, 덜 맞는 상품이다. 같은 자리에서는 최근에 올린 것이 먼저다
- 기업이 태그를 달지 않았어도 상품 정보에 그렇게 답했으면 맞는 것이다. '방수'에는 "생활 방수"라고 답한 패딩이 맞는다. 어떤 말이 어떤 답과 맞는지는 `backend/src/main/resources/search/answers-by-word.yml`에 있다
- 크기는 옵션의 크기에서 찾는다. 색도 함께 말하면 그 색과 크기를 함께 가진 옵션이 있어야 맞는다. 그 옵션이 다 팔렸으면 다른 옵션이 남아 있어도 `soldOut`이 `true`다
- 무게와 부피는 g와 ml로 바꿔 견준다. "500g 딸기"에는 0.5kg이라고 적은 딸기도 맞고, "1kg 이하 텐트"처럼 범위로도 찾는다. 상품 정보에 없으면 이름에 적힌 것을 본다
- `opposite`는 비슷한 것 가운데 찾는 것과 반대인 상품이다. "롱패딩"에 숏패딩, "두꺼운 패딩"에 얇은 패딩이다. 늘 맨 뒤에 온다
- `similar`가 `true`이면 찾는 것과 똑같지는 않은 상품이다. `match`가 `SIMILAR`이면 모두 `true`이고, `EXACT`여도 "노트북 가방"에 노트북용이 아닌 가방은 `true`로 뒤에 온다. 화면은 맞는 것과 나눠 보여 준다. 상품의 `broadcastId`는 그 상품을 파는 방송 중인 방송이고, 없으면 `null`이다
- `reason`은 기업이 등록한 것 가운데 손님이 찾은 것만 적는다. 태그를 달지 않고 이름에만 적었으면 "이름에 '휴대용'이 있어요"라고 구분한다
- 실패: 400 `VALIDATION_ERROR` 문장이 비었거나 100자가 넘을 때, `after`가 받은 `next`의 모양이 아닐 때
- AI 엔진이 꺼져 있거나 0.7초 안에 답하지 않으면 사전에 있는 말로만 찾는다. 오류가 나지 않는다. 다만 뜻이 비슷한 것으로 찾은 결과를 이어서 볼 때는 500 `INTERNAL_ERROR`다. 빈 목록을 주면 남은 상품이 없는 것처럼 보여서다. 화면은 다시 누르게 한다

### POST /api/search/{id}/choice : 찾은 결과에서 고른 방송 남기기 (R-001) · 됨
- 누가: 누구나
- 보내는 것: `{"broadcastId": 1}`. 주소의 `{id}`는 위의 답에 든 `id`다
- 성공: 200 `null`. 두 번 오면 처음 고른 것이 남는다
- 실패: 404 `NOT_FOUND` 없는 검색이거나 없는 방송

### GET /api/cart : 내 장바구니 (R-812) · 됨
- 누가: 로그인한 소비자. 자기 것만 온다
- 성공: 200
```json
{
  "items": [
    {"optionId": 2, "productId": 2, "name": "패딩", "companyNickname": "살구상점", "imageUrl": "...", "price": 90000, "stock": 5, "quantity": 1,
     "broadcast": {"id": 1, "title": "겨울 방송", "onAir": true, "hostNickname": "민지"}}
  ]
}
```
- 이름, 가격, 재고는 지금 상품의 것이다. 담을 때의 가격은 남기지 않는다. 담아도 재고를 잡아 두지 않는다
- `companyNickname`은 파는 기업이다. `broadcast.hostNickname`은 진행한 쇼호스트이고, 파는 기업이 직접 진행한 방송이면 `null`이다(R-820)
- `broadcast`는 이 방송에서 산 것으로 주문할 수 있을 때만 온다. 상품 화면에서 담았거나, 방송이 끝난 지 5분이 지났으면 `null`이다
- 같은 방송에서 담은 것끼리 이어지고, 방송이 없는 것이 맨 뒤다. 담은 때가 아니라 번호 순서라, 뺐다가 되돌리면 같은 자리로 온다
- 실패: 401, 403 소비자가 아닐 때

### POST /api/cart : 담기 (R-812) · 됨
- 누가: 로그인한 소비자
- 보내는 것: `{"optionId": 2, "broadcastId": 1, "quantity": 1}`. 방송을 보면서 담지 않았으면 `broadcastId`는 `null`이다. 뺀 것을 되돌릴 때도 이 주소에 빼기 전의 값을 보낸다
- 성공: 200 바뀐 장바구니 전체. 아래의 수량 바꾸기와 빼기도 같다
- 실패: 400 `VALIDATION_ERROR` 수량이 1~99가 아닐 때, 401, 403 소비자가 아닐 때, 404 없는 옵션, 409 `CART_FULL` 새로 담아 20가지를 넘을 때
- 결제하지 않은 주문이 돌아오면 20가지를 넘을 수 있다. 그때도 이미 담은 것은 다시 담을 수 있다
- 두 번 눌렀을 때: 이미 담은 것이면 수량을 그대로 둔다. 방송에서 다시 담으면 그 방송으로 바뀐다
- 그 방송에 나오지 않는 상품이면 방송 없이 담긴다

### PUT /api/cart/{optionId} : 수량 바꾸기 (R-812) · 됨
- 누가: 로그인한 소비자
- 보내는 것: `{"quantity": 3}`. 더한 만큼이 아니라 바꾼 뒤의 수라, 두 번 보내도 같다. 재고보다 많이 담을 수 있고, 모자란 것은 주문할 때 막는다
- 실패: 400 `VALIDATION_ERROR` 수량이 1~99가 아닐 때, 401, 403 소비자가 아닐 때, 404 담지 않은 옵션

### DELETE /api/cart/{optionId} : 빼기 (R-812) · 됨
- 누가: 로그인한 소비자
- 실패: 401, 403 소비자가 아닐 때. 이미 뺀 것을 또 빼도 200이다

### GET /api/wishes/ids : 내가 찜한 상품 번호 목록 (R-828) · 됨
- 누가: 로그인한 소비자. 자기 것만 온다
- 성공: 200 `{"productIds": [12, 5]}`. 최근 찜한 순(`wished_at DESC, product_id DESC`)이다
- 실패: 401, 403 소비자가 아닐 때

### GET /api/wishes : 내 찜 목록 (R-828) · 됨
- 누가: 로그인한 소비자. 자기 것만 온다
- 성공: 200
```json
{
  "items": [
    {
      "productId": 12,
      "name": "캐시미어 니트",
      "imageUrl": "...",
      "companyNickname": "포근상점",
      "currentPrice": 45000,
      "wishedPrice": 50000,
      "priceDrop": 5000,
      "soldOut": false,
      "wishedAt": "2026-12-31T02:00:00Z"
    }
  ]
}
```
- 최근 찜한 순(`wished_at DESC, product_id DESC`)으로 온다
- `priceDrop`은 `wishedPrice > currentPrice`일 때만 내린 금액이고, 같거나 올랐으면 `0`이다
- 품절된 상품도 목록에 남고 `soldOut`이 `true`다
- 실패: 401, 403 소비자가 아닐 때

### PUT /api/wishes/{productId} : 상품 찜하기 (R-828) · 됨
- 누가: 로그인한 소비자
- 성공: 200 `null`. 이미 찜한 상품에 다시 보내도 200이며 처음 찜한 가격(`wished_price`)과 시각(`wished_at`)을 덮어쓰지 않는다. 500개가 꽉 찬 상태에서도 이미 찜한 상품의 중복 요청은 200이다
- 실패: 400 `WISH_LIMIT_EXCEEDED` 새로 찜해 500개를 넘을 때, 401, 403 소비자가 아닐 때, 404 `NOT_FOUND` 없는 상품

### DELETE /api/wishes/{productId} : 상품 찜 해제 (R-828) · 됨
- 누가: 로그인한 소비자
- 성공: 200 `null`. 찜하지 않은 상품이나 이미 해제한 상품에 보내도 200이다. 해제 후 다시 찜하면 그때의 현재 가격이 새 `wished_price`가 된다
- 실패: 401, 403 소비자가 아닐 때

### GET, POST /api/addresses : 배송지 읽기와 더하기 (R-818)
- 누가: 로그인한 소비자. 자기 것만 읽고 바꾼다
- `GET` 성공: 200 배송지 목록. 기본이 먼저, 나머지는 새로 만든 것부터다
```json
[{"id": 5, "recipient": "...", "phone": "01000000000", "zonecode": "00000", "address": "...", "detail": "", "isDefault": true, "version": 1}]
```
- `POST` 보내는 것: 위에서 `id`와 `version`을 뺀 것. 앞뒤 빈칸은 버린다. 받는 사람 30자, 주소 200자, 상세 주소 100자까지이고 상세 주소만 비울 수 있다. 전화번호는 숫자만 9~11자리, 우편번호는 숫자 5자리다
- 성공: 201 만든 배송지. 첫 배송지는 기본이 된다. `isDefault`가 참이면 기본이 옮겨 간다. 똑같은 주소가 이미 있으면 새로 만들지 않고 그것을 준다
- 실패: 409 `ADDRESS_FULL` 이미 10개일 때, 400 `VALIDATION_ERROR` 모양이 틀렸을 때(적은 값은 로그에 남기지 않는다), 401, 403 소비자가 아닐 때

### PUT, DELETE /api/addresses/{id} : 배송지 고치기와 지우기 (R-818)
- 고치기: `PUT`에 더하기와 같은 값과 고치기 시작할 때 본 `version`을 보낸다. 성공하면 200 고친 배송지이고 `version`이 하나 는다. 저장된 것이 보낸 것과 이미 같으면 버전이 달라도 200이다(답을 못 받아 다시 보낸 것). `isDefault`가 거짓이어도 기본을 풀지 않는다
- 기본 정하기: `PUT /api/addresses/{id}/default`. 200 그 배송지. 버전은 그대로다
- 지우기: `DELETE /api/addresses/{id}?version=1`. 200 `null`. 이미 없어도 200이다. 기본을 지우면 가장 새로 만든 것이 기본이 된다
- 실패: 409 `ADDRESS_CHANGED` 그사이 고쳤을 때, 404 `NOT_FOUND` 고치거나 기본으로 정할 것이 없거나 남의 것일 때, 400, 401, 403

### POST /api/orders : 주문하기 (R-803, R-804, R-805, R-808, R-813) · 됨
- 누가: 로그인한 소비자
- 헤더: `Idempotency-Key: <UUID>`. '구매'를 누를 때 하나 만든다
- 보내는 것: `{"items": [{"optionId": 2, "broadcastId": 1, "quantity": 1, "unitPrice": 90000}]}`. `broadcastId`는 그 상품을 산 방송이고, 상품마다 달라도 된다. `unitPrice`는 화면에서 본 가격이고, 낼 돈은 서버가 계산한다. 장바구니에서 살 때는 `"fromCart": true`를 더한다. 받는 곳은 `"delivery": {"addressId": 5, "version": 1}`로 화면에서 본 배송지의 번호와 버전을 보낸다. 주문할 때의 주소를 주문에 옮겨 적는다(#459)
- 성공: 201. 재고를 잡았고, 아직 산 것은 아니다
```json
{"orderId": 31, "totalAmount": 90000, "orderedAt": "...",
 "payment": {"id": "<UUID>", "clientKey": "test_ck_...", "orderName": "숏 패딩 외 1건", "payUntil": "..."}}
```
- 화면은 `payment`로 토스의 결제창을 연다. `id`를 토스의 `orderId`로 보낸다. `clientKey`는 화면에 드러나도 되는 키다. 창에서 확인을 마치면 아래의 `confirm`을, 그만두면 `abandon`을 부른다. `payUntil`(10분 뒤)까지 결제하지 않으면 재고가 풀린다 (결정 [#336](adr.md#4-3-데이터와-주문))
- 실패: 503 `PAYMENT_UNAVAILABLE` 서버에 토스의 테스트 키가 없을 때, 409 `OUT_OF_STOCK` 재고가 모자랄 때, 409 `PRICE_CHANGED` 본 가격과 지금 가격이 다를 때, 409 `IDEMPOTENCY_KEY_REUSED` 같은 번호로 다른 것을 살 때, 409 `INVALID_STATE` 켜지 않은 방송이거나 끝난 지 5분이 지난 방송일 때, 404 없는 옵션, 없는 방송이거나 이 방송에 없는 상품, 400 `VALIDATION_ERROR` 요청 번호가 없거나 수량이 1~99가 아니거나 같은 옵션을 두 번 담았거나 낼 돈이 100원보다 적을 때, 401, 403 소비자가 아닐 때
- 배송지를 그사이 고쳤거나 지웠거나 남의 것이면 409 `ADDRESS_CHANGED`이고 주문, 재고, 장바구니가 그대로다. `delivery`가 없으면 400 `VALIDATION_ERROR`다. 같은 요청 번호의 앞 주문을 먼저 찾으므로, 다시 보낸 것은 배송지를 고치거나 지웠어도 처음의 답이 온다. 같은 번호에 다른 배송지를 보내면 409 `IDEMPOTENCY_KEY_REUSED`다. 결제하지 않고 끝난 주문의 받는 곳은 지운다
- `fromCart`가 참이면 산 것이 같은 트랜잭션에서 장바구니에서 빠진다. 보낸 수량만큼 담겨 있지 않으면 409 `CART_CHANGED`이고 아무것도 사지지 않는다. 그래서 창 두 개에서 같은 장바구니를 주문해도 한 번만 사진다. 보내지 않으면 장바구니를 건드리지 않는다
- 한 번에 20가지까지 담는다. 하나라도 재고가 모자라면 아무것도 사지지 않는다
- `broadcastId`가 `null`이면 방송과 상관없이 산 상품이다. 방송 하나라도 살 수 없으면(끝난 지 5분이 지남) 아무것도 사지지 않는다
- 사고 나면 1초쯤 뒤 그 상품이 나오는 방송 중인 방송 모두와 주문한 방송에 `STOCK_CHANGED`가 간다(6장). 주문한 방송은 끝났어도 받는다
- 두 번 눌렀을 때: 주문은 하나만 생기고 같은 답이 온다. 답을 못 받아 같은 번호로 다시 보내면, 그사이 다 팔리거나 가격이 바뀌었어도 처음의 답이 온다. 앞의 요청이 아직 처리되는 중이면 끝날 때까지 기다렸다가 답한다. 실패한 주문은 남지 않으므로 같은 번호로 다시 사도 된다
- 방송이 끝난 뒤 5분까지 그 방송으로 살 수 있다 (R-504, 결정 [#187](https://github.com/pinn99k/final_jungle/issues/187)). 5분이 지나도 제때 산 주문을 같은 번호로 다시 보내면 처음의 답이 오고, 방송과 상관없이 사는 것은 된다
- 산 것을 모두 취소한 주문을 같은 번호로 다시 보내면 409 `ORDER_CANCELED`다. 처음의 답을 주면 취소한 것을 샀다고 알리게 된다
- 같은 번호로 다시 보냈을 때 이미 결제했으면 `payment`가 `null`이다. 결제하지 않고 끝났거나 `payUntil`이 지났으면 409 `PAYMENT_FAILED`이고, 다시 사려면 새 번호로 보낸다. 토스의 답을 기다리는 중이면 409 `PAYMENT_CONFIRMING`이다

### POST /api/payments/{id}/confirm : 결제 승인하기 (R-815) · 됨
- 누가: 그 주문을 한 소비자. `id`는 주문하기의 답에 있는 `payment.id`다
- 보내는 것: `{"paymentKey": "...", "amount": 90000}`. 둘 다 토스가 화면에 준 값이다
- 성공: 200 `payment`가 `null`인 주문하기의 답. 이때 산 것이 되고 내 주문에 나온다
- 실패: 409 `PAYMENT_FAILED` 카드가 거절됐거나 10분이 지났거나 이미 그만둔 주문일 때(까닭은 `message`에 있다), 409 `PAYMENT_CONFIRMING` 토스의 답을 아직 모를 때, 503 `PAYMENT_UNAVAILABLE` 서버에 토스의 테스트 키가 없을 때, 400 `VALIDATION_ERROR` 주문한 금액과 다르거나 다른 주문에 쓴 결제 번호이거나 결제 번호의 모양이 아닐 때, 401, 403 소비자가 아닐 때, 404 `NOT_FOUND` 없는 결제이거나 남의 결제
- `PAYMENT_CONFIRMING`이면 돈이 나갔을 수도 있다. 실패라고 알리지 않고 같은 것을 다시 보내 묻는다. 여러 번 보내도 한 번만 결제된다

### POST /api/payments/{id}/abandon : 결제 그만두기 (R-813) · 됨
- 누가: 그 주문을 한 소비자
- 성공: 200 `null`. 재고가 바로 풀리고, 장바구니에서 산 것이면 다시 담긴다. 이미 끝난 것을 또 그만둬도 200이다
- 실패: 409 `PAYMENT_CONFIRMING` 승인을 부탁한 뒤라 그만둘 수 없을 때, 409 `INVALID_STATE` 이미 결제했을 때. 이 둘은 결제하지 않은 것이 아니다. 화면은 앞의 것이면 알 때까지 다시 묻고, 뒤의 것이면 같은 번호로 주문을 물어 결과를 보인다. 그리고 401, 403 소비자가 아닐 때, 404 `NOT_FOUND` 없는 결제이거나 남의 결제

### 주문을 붙여 판매자에게 문의하기 (R-821, #362)

- 내 주문의 각 상품에 `inquirySeller`로 판매 기업의 `id`와 `name`을 준다. 결제 승인 기록이나 판매 기업이 없으면 null이다. 화면은 임시 계정에 문의를 제공하지 않는다.
- `GET /api/orders/{id}/inquiries/{companyId}`는 해당 주문의 정식 구매자 또는 그 주문에 상품이 있는 해당 기업이 읽는다. 답은 `{status, messages}`다. 글은 오래된 순이며 `id, inquiryId, author, body, createdAt`을 담는다. 글쓴이는 `BUYER` 또는 `COMPANY`다.
- 상태는 첫 문의 전 `NEW`, 답변 대기 `WAITING`, 답변 완료 `ANSWERED`, 마지막 답변 후 7일이 지난 `CLOSED`다. 종료 뒤 새 문의는 다른 `inquiryId`를 받는다. 종료된 대화도 함께 읽는다.
- 같은 주소의 `POST`에 CSRF 토큰과 `{"body":"언제 출발하나요?","lastMessageId":0,"startNew":true}`를 보낸다. 글이 있으면 마지막 글 번호를 보낸다. 처음과 종료 후에만 새 문의로 보낸다. 기업은 답변을 기다리는 문의에만 쓴다. 성공하면 200과 null을 돌려주며 대화를 다시 읽는다.
- `GET /api/seller/order-inquiries?before=번호`는 기업 본인만 읽는다. 처음에는 before를 뺀다. 주문별 최근 글 번호 내림차순으로 30개씩 `{entries, nextBefore}`를 준다. 항목은 `orderId, productName, status, updatedAt`이다. 상품명은 자사 첫 품목이다. 다음 페이지가 없으면 nextBefore는 null이다.
- 로그인 전 401, 허용하지 않은 역할은 403, 타인이나 임시 계정, 승인되지 않은 주문, 기업이 아직 질문을 받지 않은 대화 조회는 404다. 빈 글이나 1,000자 초과는 400, 마지막 글 번호나 상태가 달라지면 409 `INVALID_STATE`다. 실패하면 내용을 남겨 두고 수동으로 다시 확인한다.

### 기업 주문함과 송장 등록 (R-834, R-825, #361)

기업 로그인과 본인 상품이 필요하다. 로그인 전 401, 다른 역할 403, 자사 상품이 없거나 승인 기록 없는 주문은 없는 번호와 같은 404다. 주문과 결제 양쪽이 `PAID`여야 한다. 쓰기에는 기존 CSRF 토큰이 필요하다.

- `GET /api/seller/orders?status=NEW&before=번호`는 해당 상태의 주문을 번호 내림차순으로 30건씩 준다. 첫 조회는 `before`를 뺀다. 답은 `{orders, nextBefore}`다. 끝이면 `nextBefore`는 null이다.
- `GET /api/seller/orders/{id}`는 목록의 주문 하나와 같은 답이다. 주문 번호 `id`, 주문 시각 `orderedAt`, `status`, 자사 상품 합계 `subtotal`, 자사 취소액 `canceledAmount`, `items`, `preparedAt`, `carrier`, `trackingNumber`, `shippedAt`을 준다. 아직 정해지지 않은 값은 null이다.
- `items`에는 자사 주문 상품의 `id`, `name`, `optionName`, `unitPrice`, `quantity`, `canceledQuantity`만 있다. 모두 취소하면 `CANCELED`, 남은 수량이 있으면 새 주문 `NEW`, 보낼 것 `PREPARING`, 보낸 것 `SHIPPED` 중 하나다.
- `PUT /api/seller/orders/{id}/prepare`는 본문 없이 준비를 시작한다. `PUT /api/seller/orders/{id}/shipment`는 아래처럼 남은 모든 품목과 수량을 함께 보낸다. 둘 다 성공하면 200과 갱신한 주문을 준다. 같은 내용으로 다시 보내도 덮어쓰지 않는다.

```json
{"carrier":"살구택배","trackingNumber":"001234567890","items":[{"orderItemId":7,"quantity":2}]}
```

- 택배사명은 한글·영문·숫자·공백 1~30자로 글자가 필요하다. 송장은 숫자를 포함한 영문·숫자·중간 붙임표 6~40자다. 형식 오류는 400 `VALIDATION_ERROR`다. 실제 운송장 여부는 조회하지 않는다.
- 전부 취소, 준비 전 발송, 남은 품목이나 수량 변경, 다른 송장 재등록은 409 `INVALID_STATE`다. 다시 읽고 확인한다.

### GET /api/orders?before=번호 : 내 주문 목록 (R-807, R-808) · 됨
- 누가: 로그인한 소비자. 자기 주문만 온다
- 보내는 것: `before`는 이어서 읽을 때만 보낸다. 앞 답의 `nextBefore`를 그대로 넣는다
- 성공: 200
```json
{
  "orders": [
    {"id": 31, "orderedAt": "2026-12-27T11:05:02Z", "canceledAt": "2026-12-28T01:20:00Z",
     "totalAmount": 270000, "canceledAmount": 90000, "refundingAmount": 0,
     "items": [{"id": 77, "productId": 2, "name": "패딩", "optionName": "아이보리 / M",
                "imageUrl": "...", "unitPrice": 90000, "quantity": 3, "canceledQuantity": 1,
                "shipping": {"status": "PREPARING", "carrier": null, "trackingNumber": null},
                "broadcast": {"id": 1, "title": "겨울 방송", "hostNickname": "수아"}}]}
  ],
  "nextBefore": null
}
```
- 최근 주문부터 30개씩 온다. 더 없으면 `nextBefore`가 `null`이고, 산 것이 없으면 `orders`가 빈 목록이다
- `name`, `optionName`, `unitPrice`는 살 때의 것이라 상품이 바뀌어도 그대로다. `optionName`은 산 색과 크기이고, 나누지 않고 파는 상품이거나 이 칸이 생기기 전의 주문이면 `null`이다. `imageUrl`은 지금 상품의 사진이다
- 방송과 상관없이 산 상품은 `broadcast`가 `null`이다
- 취소해도 `quantity`와 `totalAmount`는 산 그대로다. 취소한 만큼은 `canceledQuantity`와 `canceledAmount`에 따로 온다. 두 금액이 같으면 모두 취소한 주문이다
- 결제한 주문만 온다. `refundingAmount`는 취소한 금액 가운데 아직 돌려받지 못한 것이다
- 상품마다 `shipping`이 추가된다. 준비 전부터 `{"status":"PREPARING","carrier":null,"trackingNumber":null}`이고, 송장을 등록하면 `status`가 `SHIPPED`로 바뀌고 나머지 두 값이 채워진다. 전량 취소한 품목과 승인 기록 없는 옛 주문은 null이다. 상세와 취소 응답에도 같다
- `canceledAt`은 마지막으로 취소한 때다. 취소한 것이 없으면 `null`이다
- 실패: 400 `before`가 숫자가 아닐 때, 401, 403 소비자가 아닐 때

### GET /api/orders/{id} : 내 주문 하나 (R-807, R-002) · 됨
- 누가: 그 주문을 산 소비자
- 성공: 200 목록의 주문 하나와 같은 답
- 실패: 400 `id`가 숫자가 아닐 때, 401, 403 소비자가 아닐 때, 404 `NOT_FOUND` 없는 주문이거나 남의 주문. 둘을 똑같이 답해 남의 주문이 있는지 알 수 없다

### POST /api/orders/{id}/cancel : 주문 취소하기 (R-819) · 됨
- 누가: 그 주문을 산 소비자
- 헤더: `Idempotency-Key: <UUID>`. 취소를 한 번 하려고 할 때 하나 만든다
- 보내는 것: `{"items": [{"orderItemId": 77, "quantity": 1}]}`. `orderItemId`는 상품 번호가 아니라 내 주문의 `items[].id`다
- 성공: 200 목록의 주문 하나와 같은 답
- 실패: 409 `INVALID_STATE` 남은 것보다 많이 취소하거나 이 주문에 없는 상품일 때, 409 `IDEMPOTENCY_KEY_REUSED` 같은 번호로 다른 것을 취소할 때, 400 `VALIDATION_ERROR` 요청 번호가 없거나 고른 것이 없거나 수량이 1~99가 아니거나 같은 상품을 두 번 적었을 때, 401, 403 소비자가 아닐 때, 404 `NOT_FOUND` 없는 주문이거나 남의 주문
- 고른 것 가운데 하나라도 취소할 수 없으면 아무것도 취소되지 않는다. 취소한 만큼 재고를 돌려놓는다. 준비 중까지 가능하다. 이미 보낸 상품이 있으면 해당 상품을 포함한 새 요청 전체를 409 `INVALID_STATE`로 거절한다. 앞서 성공한 요청을 그대로 다시 보내면 지금 주문을 돌려준다
- 취소한 만큼 토스에 환불을 부탁한다. 토스가 답하지 않아도 취소는 끝나 200이고, 돌려줄 돈은 `refundingAmount`로 온다. 서버가 다섯 번까지 다시 부탁한다 (결정 [#336](adr.md#4-3-데이터와-주문))
- 두 번 눌렀을 때: 같은 번호면 한 번만 취소되고 환불도 한 번만 부탁한다. 앞의 것이 환불의 답을 기다리는 중이면 뒤의 것은 기다리지 않고 답하므로 `refundingAmount`만 다를 수 있다. 번호가 없으면 3개 가운데 하나를 취소하려다 둘이 취소된다
- 취소하고 1초쯤 뒤, 살 때와 같은 방송들에 `STOCK_CHANGED`가 간다(6장)

## 6. 실시간 소식

서버가 먼저 화면으로 보내는 것(채팅, 안내, 경고)을 적는다. 화면은 방송에 들어올 때 `/ws`에 웹소켓을 하나 잇고, 나가면 끊는다. 웹소켓은 한 번 이어 두면 서버와 화면이 아무 때나 서로 보낼 수 있는 통로다. 그 위에서 주소를 나눠 쓰는 약속으로 STOMP를 쓴다.

| 주소 | 방향 | 누가 | 오가는 것 | 지금 |
|---|---|---|---|---|
| `/sub/broadcasts/{id}` | 서버에서 화면으로 | 누구나 | 그 방송을 보는 모두에게 가는 소식 | 됨 |
| `/user/queue/notices` | 서버에서 화면으로 | 로그인한 본인 | 한 사람에게만 가는 소식. 그 사람이 연 모든 창에 가므로, 방송 화면은 `broadcastId`가 지금 방송과 같은 것만 쓴다 | 됨 |
| `/pub/broadcasts/{id}/chat` | 화면에서 서버로 | 로그인한 사람 | 채팅 쓰기 | 됨 |

이 표에 없는 주소는 모두 막고, 요청한 사람의 연결만 끊는다. 로그아웃하거나 로그인이 풀리면 그 로그인으로 이은 연결도 끊는다.

소식은 모두 같은 모양이다.

```json
{"type": "PRODUCT_CHANGED", "broadcastId": 1, "data": {"productId": 2, "eventId": 57, "offsetMs": 200000, "endedMs": null}}
```

아래 표의 소식을 모두 보내고 있다. 새 소식은 이 표에 한 줄을 더하고, 서버에서는 `RealtimePublisher`로만 보낸다.

| `type` | 언제 | 누구에게 | `data` | 만들 플로우 |
|---|---|---|---|---|
| `BROADCAST_STARTED` | 방송이 켜졌다. 영상 없이 켠 방송에 영상이 붙었을 때도 간다 | 모두 | `{"startedAt": "...", "playbackUrl": "..."}`. 영상이 없으면 `playbackUrl`이 `null`이다 | 1 |
| `BROADCAST_ENDED` | 방송이 끝났다. 최대 방송 시간이 지나 서버가 끝냈을 때도 간다 | 모두 | `{"endedAt": "...", "endReason": "HOST"}` | 1 |
| `SOUND_CHANGED` | 위험한 말이 나와 소리가 꺼졌거나 다시 켜졌다 | 모두 | `{"off": false, "version": 2, "note": "방금 한 말을 사과했어요"}`. `version`이 큰 쪽이 새것이다. `note`는 바로잡아서 켜졌을 때만 있다. 걸린 말, 까닭, 푼 방법은 넣지 않는다 | 9 |
| `SPEECH_WARNINGS_CHANGED` | 위험한 말이 걸렸거나 풀렸다 | 진행자 | `GET /api/broadcasts/{id}/speech-warnings`와 같다. 모두 풀렸으면 `released`에 푼 방법이 있다 | 9 |
| `CHAT_MESSAGES` | 새 글이 올라왔다. 조용한 방송의 글은 바로, 이어서 올라온 글은 0.2초마다 묶어서 간다 | 모두 | `{"chats": [{"id": 121, "nickname": "지민", "body": "세탁기 돌려도 돼요?", "offsetMs": 240000}]}`. 화면은 `id` 순서로 놓는다 | 5 |
| `CHAT_ACCEPTED` | 내 글이 올라갔다. `CHAT_MESSAGES`보다 먼저 올 수도, 늦게 올 수도 있다 | 본인 | `{"clientId": "<UUID>", "chat": {"id": 121, …}}`. `chat`은 `CHAT_MESSAGES`의 글과 같다 | 5 |
| `CHAT_REJECTED` | 내 글이 올라가지 않았다 | 본인 | `{"clientId": "<UUID>", "code": "CHAT_REPEATED", "retryAfterSeconds": 10, "warning": {"count": 2, "limit": 3, "nextRestSeconds": 60}}`. `retryAfterSeconds`와 `warning`은 도배해서 쉬는 동안에만 있고 나머지는 `null`이다. 다른 방송에서 도배해 쉬는 중이고 이 방송에서는 경고가 없으면 `warning`만 `null`이다. 이 방송에서 받은 경고가 `count`번이고, `limit`번을 넘으면 `nextRestSeconds`초씩 쉰다. `nextRestSeconds`가 `null`이면 방송이 끝날 때까지다 | 5 |
| `VIEWER_COUNT` | 방송 중 5초마다 현재 시청자 수를 보낸다. 같은 브라우저는 한 명으로 센다 | 모두 | `{"count": 12}`. 인원이 변하지 않거나 0명이어도 보낸다 | 5 |
| `LIKES_CHANGED` | 좋아요를 누르거나 취소한 사람이 있었다. 몇 명이 눌러도 1초에 한 번만 간다 | 모두 | `{"count": 12}`. 늘어난 만큼이 아니라 지금의 수다 | 5 |
| `NOTICE_CHANGED` | 새 공지가 올라왔다. 앞의 공지는 내려간다 | 모두 | `{"body": "오늘만 20% 할인", "postedAt": "..."}` | 5 |
| `HOST_LINE` | AI 진행자가 한마디를 한다 (초안) | 모두 | `{"id": "9f2c1a-12", "text": "모자는 없어요.", "sounds": [{"url": "/api/broadcasts/1/host-sounds/0f…", "ms": 2100}], "startsInMs": 950, "durationMs": 2100, "faces": [{"atMs": 0, "emotion": "relaxed"}], "energy": 1.0, "gesture": "nod", "productId": 2, "replyTo": {"nickname": "지민", "text": "모자 있어요?"}}`. 받은 때부터 `startsInMs` 뒤에 말을 시작한다. 두 시계가 다를 수 있어 시각을 보내지 않는다. 들어왔을 때 이미 하고 있던 말이면 음수다. `sounds`는 이어서 트는 소리이고, 비어 있으면 자막만 보이고 입은 움직이지 않는다. `faces`는 말하는 동안의 표정으로 `neutral`, `relaxed`, `happy`, `surprised`, `sad` 가운데 하나다. `gesture`는 `idle`, `greet`, `show`, `nod`, `think`, `bow` 가운데 하나다. `energy`는 평소가 1이고 0.4까지 내려간다. 답하는 말이 아니면 `replyTo`가 `null`이다 | AI 방송 |
| `HOST_CUT` | AI 진행자가 하던 말을 끊었다 (초안) | 모두 | `{"lineId": "9f2c1a-12", "stopAfterMs": 970}`. 그 말을 시작한 때부터 세어 이 자리에서 소리, 입, 자막을 함께 멈춘다 | AI 방송 |
| `HOST_REPLY` | AI가 손님의 글에 답했다 (초안) | 모두 | `{"id": "9f2c1a-12", "after": 340, "nicknames": ["지민"], "body": "모자는 없어요.", "by": "HOST"}`. `after`번 채팅 바로 뒤에 놓는다. 같은 `id`가 다시 오면 길어진 답이라 바꿔 놓는다. `by`는 말로 답한 진행자(`HOST`)이거나 글로만 답한 관리봇(`MANAGER`)이다 | AI 방송 |
| `HOST_SOUNDS` | 곧 쓸 소리를 만들어 두었다 (초안) | 모두 | `{"urls": ["/api/broadcasts/1/host-sounds/0f…"]}`. 화면은 미리 받아 둔다. 곧 할 말과, 다 팔렸을 때처럼 갑자기 할 말이다 | AI 방송 |
| `PRODUCT_CHANGED` | 소개하는 상품이 바뀌었거나 설명이 끝났다 | 모두 | 4장의 `current`와 같다 | 7 |
| `STOCK_CHANGED` | 이 방송에 나오는 상품이 팔렸거나, 주문이 취소됐거나, 기업이 재고를 바꿨다. 다른 방송에서 팔리거나 취소됐을 때도 간다. 끝난 방송에는 그 방송의 주문일 때와, 끝난 지 5분이 안 됐는데 기업이 재고를 바꿨을 때만 간다. 몇 명이 사도 1초에 한 번만 간다 | 모두 | `{"stocks": [{"optionId": 2, "stock": 4}]}`. 바뀐 옵션만 오고, `stock`은 바뀐 만큼이 아니라 지금 재고다 | 4 |

### /pub/broadcasts/{id}/chat : 채팅 쓰기 (R-704, R-404, R-415, R-715) · 됨

- 일반 글은 기존 형식 그대로다. 소비자가 질문을 체크하면 `{clientId,body,question:true,questionProductId}`를 보낸다. 방송에 속한 공개 상품을 골라야 한다. 최근 채팅과 수신 글은 질문일 때만 `questionProductId`가 있다. 실패하면 일반 글로 내보내지 않는다.
- 기업이 공개 라이브 질문에 답하면 해당 방송에 `LIVE_QUESTION_ANSWERED`를 보낸다. `{id,productId,question,answer,afterChatId}`에서 id는 문의 번호다. 답변 시점의 마지막 채팅 번호 `afterChatId`(채팅이 없으면 0)를 기준으로 최근 채팅과 순서를 맞춘다. 중복은 한 번만 표시한다. 방송 종료 뒤에는 보내지 않는다.
- 보내는 것: `{"clientId": "<UUID>", "body": "세탁기 돌려도 돼요?"}`. 200자까지
- 성공: 모두에게 `CHAT_MESSAGES`가, 쓴 사람에게 `CHAT_ACCEPTED`가 간다. 쓴 사람이 창을 여러 개 열었으면 모든 창에 가므로, 화면은 `clientId`가 자기가 보낸 것일 때만 입력칸을 비운다
- 전화번호와 주소는 거절하지 않고 `***-****-****`처럼 가려서 올린다. 쓴 사람에게도 가린 글이 간다. 무엇을 가리는지는 결정 [#207](adr.md#4-3-데이터와-주문)에 있다
- 실패: 쓴 사람에게 `CHAT_REJECTED`가 간다. 빈 글이거나 200자를 넘으면 `VALIDATION_ERROR`, 방송 중이 아니면 `INVALID_STATE`, 목록에 있는 욕이 들었거나 글 전체가 "꺼져"처럼 쏘아붙이는 말뿐이면 `PROFANITY`(결정 [#348](adr.md#4-3-데이터와-주문). 이 방송에 10초 안에 쓴 글과 이어서 욕이 될 때도. 결정 [#245](adr.md#4-3-데이터와-주문)), 다른 방송에 쓴 글의 번호를 다시 쓰면 `IDEMPOTENCY_KEY_REUSED`
- 도배: 3초에 5개나 30초에 10개를 넘으면 `CHAT_TOO_FAST`(30초의 것은 쉬고 나면 처음부터 센다), 30초 안에 같은 말을 세 번째 쓰면 `CHAT_REPEATED`다. 둘 다면 `CHAT_REPEATED`가 간다. 그때부터 쉬는 동안 어느 방송에 무엇을 써도 같은 까닭과 남은 시간이 온다. 그동안 또 보내도 시간과 경고는 늘지 않는다. 막힌 글을 쉬고 나서 같은 `clientId`와 같은 글로 다시 보내면 올라간다 (결정 [#232](adr.md#4-3-데이터와-주문), [#348](adr.md#4-3-데이터와-주문))
- 도배할 때마다 경고가 하나 쌓인다. 세 번째까지는 10초, 여섯 번째까지는 1분을 쉰다. 그다음부터는 이 방송에 쓸 때마다 `CHAT_BANNED`가 오고, 다른 방송에는 쓸 수 있다. `CHAT_BANNED`는 같은 사람이 연 다른 창에서도 쓰는 칸을 닫는다. 5분 동안 도배하지 않으면 경고를 처음부터 센다 (결정 [#238](adr.md#4-3-데이터와-주문))
- 두 번 보냈을 때: 글은 하나만 남고, 쓴 사람에게 `CHAT_ACCEPTED`만 한 번 더 간다. 모두에게는 다시 보내지 않는다. 화면은 답에 담긴 글을 목록에 넣는다. 첫 답을 놓친 사이에 글이 50개 넘게 올라왔으면 최근 글을 다시 읽어도 내 글이 없기 때문이다

### 놓치지 않는 법
- **저장이 먼저, 보내기는 그다음이다.** DB에 저장한 뒤에 소식을 보낸다. 거꾸로 하면 저장하지 못한 글이 화면에만 보인다.
- **듣기가 먼저, 읽기는 그다음이다.** 화면은 `/sub/broadcasts/{id}`를, 로그인했으면 `/user/queue/notices`도 듣기 시작한 뒤에 4장의 방송과 채팅을 읽는다. 거꾸로 하면 그 사이에 온 소식을 놓친다. 듣겠다고 할 때 `receipt` 헤더에 아무 글자나 넣으면, 서버가 듣기를 시작한 뒤 같은 글자로 `RECEIPT`를 보낸다. 이것을 받은 뒤에 읽는다.
- **끊겼다가 이어지면** 그사이 소식은 다시 오지 않는다. 처음처럼 듣고 나서 다시 읽는다. 채팅은 최근 50개를 다시 읽어 가진 것과 합친다. 마지막 번호 뒤부터만 읽으면, 두 글이 동시에 저장될 때 뒤 번호가 먼저 보여서 앞 번호의 글을 놓친다.
- **늦게 오거나 두 번 온 소식은 버린다.** 가지고 있는 `eventId`보다 작거나 같은 `PRODUCT_CHANGED`와, 가지고 있는 `postedAt`보다 이르거나 같은 `NOTICE_CHANGED`, 이미 있는 `id`의 채팅이 그렇다 (R-004). `LIKES_CHANGED`는 번호가 없다. 수가 바뀔 때마다 그 뒤에 센 수가 다시 가므로, 늦게 온 옛 수가 잠깐 보여도 다음 소식에서 맞는다. `STOCK_CHANGED`도 번호가 없다. 서버가 한 곳에서 1초 간격으로 지금 재고를 읽어 보내므로 나중에 온 것이 맞다.

## 7. AI 엔진

AI 엔진이 백엔드나 진행 화면과 주고받는 것을 적는다. 백엔드는 AI 엔진의 주소를 `AI_ENGINE_URL`에서, AI 엔진은 백엔드의 주소를 `BACKEND_URL`에서 읽는다.

### POST /scripts/questions : 상품을 읽고 기업에게 물어볼 것 찾기 (R-1003) · 초안
- 보내는 것: `{"title": "겨울 패딩 모음", "company": "포근상점", "products": [...], "trends": [...], "answers": [...]}`
- `answers`: 기업이 전에 적은 답(R-408). `[{"id": "q1", "productId": 2, "question": "모자를 뗄 수 있나요?", "answer": "네", "savedAt": "..."}]`. 처음 맡기는 상품이면 비어 있다. 여기에 답이 있는 것은 묻지 않는다. 글자까지 같은 질문을 또 주면 백엔드가 뺀다
- `products`: 소개할 순서대로 `{"id": 2, "name": "덕다운 롱패딩", "kind": "패딩", "price": 129000, "description": null, "features": [{"label": "무게", "value": "960g"}], "notices": [], "blanks": [{"label": "방수", "choices": ["안 돼요", "생활 방수", "완전 방수"]}]}`. `features`는 파는 색과 크기처럼 손님이 고르기 전에 찾는 것, `notices`는 그 밖에 법으로 알리는 것, `blanks`는 기업이 적지 않은 칸이다. 재고는 보내지 않는다. 대본은 방송 하루 전에 써서 그사이 팔린다
- `trends`: `[{"say": "패딩 검색이 7일 동안 84번 있었어요. 그 앞 7일은 40번이에요.", "source": "SALGU 검색, 12월 22일~12월 29일", "url": null}]`. 백엔드가 센 요즘 숫자다. 물어볼 것과 소개할 순서를 정할 때만 본다. 열 번이나 열 명이 되지 않으면(임시) 보내지 않아 비어 있을 때가 많다
- 성공: 200 `{"questions": [{"productId": 2, "question": "모자를 뗄 수 있나요?"}]}`. 10개까지다. 물을 것이 없으면 비어 있고, 전에 적은 답도 없으면 백엔드는 바로 대본을 쓰게 한다
- 실패: 422 보낸 모양이 다를 때, 502 모델이 답하지 않거나 답이 약속한 모양이 아니거나 하루 금액 상한에 닿았을 때, 503 대본을 쓸 모델을 고르지 않은 서버일 때
- 백엔드는 1분까지 기다린다(임시)

### POST /scripts : 방송 대본 쓰기 (R-1003) · 초안
- 보내는 것: 위와 같다. `answers`에 `[{"id": "q1", "productId": 2, "question": "모자를 뗄 수 있나요?", "answer": "네"}]`이 들어 있다. 기업이 비워 둔 답은 `null`이고, 모른다고 말하는 이야기만 쓸 수 있다. 그 번호를 `facts`에 적어도 백엔드가 뺀다
- 성공: 200 `{"plan": "...", "order": [2, 1], "worries": ["무겁지 않나"], "stories": [{"productId": 2, "topic": "가격", "must": ["price"], "facts": ["p2.price"], "when": ["처음 꺼낼 때"], "examples": ["{가격}이에요."]}], "events": [{"event": "SOLD_OUT", "examples": ["{상품}이 다 나갔어요."]}]}`. 이야기의 칸은 4장의 `script.stories`와 같다. `events`는 방송 중에 생기는 일마다 할 말이고, 백엔드가 `event`가 적힌 이야기로 바꿔 맨 뒤에 붙인다. `must`는 `ai`(AI라고 밝히기), `price`, `size` 가운데서 고른다
- 답의 모양과 말투 예시는 AI 엔진이, 상품과 맞는지는 백엔드가 확인한다. AI 엔진은 근거에 없는 숫자, 남은 수량, 하면 안 되는 말이 든 예시를 빼고 준다. `order`에 방송에 없는 번호나 겹친 번호가 있으면 백엔드가 그것만 빼고, 빠진 상품은 담은 순서로 뒤에 붙인다. 이야기에 방송에 없는 상품, 상품 정보에 없는 근거, 숫자로 적은 가격이 있거나, AI라고 밝히는 이야기나 어느 상품의 가격 이야기가 빠졌으면 백엔드가 버리고 다시 시킨다. `events`가 틀리거나 빠진 것으로는 버리지 않는다. 틀린 말만 빼고 앞의 다섯 개를 쓰며, 남은 말이 없는 일은 정해 둔 말로 채운다
- 실패: 위와 같다. 백엔드는 5분까지 기다린다(임시)
- 서버 설정 `SCRIPT_WRITER`로 쓸 모델을 고른다. `fake`이면 돈을 쓰지 않고 '(가짜 대본)'이라고 적힌 답이 온다. `sonnet`이면 AWS로 Claude Sonnet 5.6을 부르고 돈이 나간다. 하루 상한은 $2다(임시). `ollama`는 AWS 권한이 없는 PC에서 쓰는 시험용이다. AI 진행자의 키와 모델로 부르고, 하루 상한 `AI_HOST_DAILY_USD`를 방송과 함께 쓴다. `AI_SPENT_FILE`에 파일 이름을 적으면 AI 엔진을 껐다 켜도 이 상한을 이어서 센다

### PUT /host/{id} : AI 진행자를 준비시키기 (R-1005) · 초안
- 언제: 시작 5분 전(임시). 방송 중에 AI 엔진이 다시 켜졌으면 남은 시간으로 다시 보낸다
- 보내는 것: `{"title": "겨울 패딩 모음", "company": "포근상점", "now": "2026-12-31 목요일 20:00 (방송 시작)", "minutes": 40, "products": [...], "answers": [...], "order": [2, 1], "worries": [...], "stories": [...]}`. `products`는 위의 `POST /scripts`처럼 1~50개이고, 지금의 가격과 `"options": [{"color": "검은색", "size": "S", "stock": 4}]`이 더 있다. `stories`는 승인한 대본에서 기업이 뺀 이야기를 뺀 것이다
- 성공: 202 `{"state": "preparing"}`. 같은 방송을 이미 준비했으면 버리고 처음부터 한다
- 실패: 422 보낸 모양이 다를 때, 503 AI 엔진이 막 켜져 목소리를 여는 중일 때. 503은 7장의 `/host`로 시작하는 주소 모두에서 올 수 있고, 몇 초 뒤에 다시 부르면 된다
- 답을 받지 못했으면 다시 보내지 않고 아래의 주소로 먼저 묻는다. 준비가 이미 시작됐을 수 있고, 또 보내면 처음부터 다시 하느라 돈이 두 번 나간다

### POST /host/{id}/beat : 생긴 일을 알리고 한 말 가져오기 (R-1005, R-1006) · 초안
- 백엔드가 0.5초마다 부른다(임시). 부르는 쪽은 늘 백엔드이고 AI 엔진은 백엔드를 부르지 않는다. 1분 동안 부르지 않으면 AI 엔진이 그 방송을 버린다
- 보내는 것: `{"seen": 41, "turn": 12, "open": true, "events": [...]}`. `seen`은 마지막으로 받은 소식의 번호, `open`은 방송이 켜졌는지다. `events`는 지난번 뒤에 생긴 일이고 한 번에 500개까지다
- `turn`: `events` 한 묶음의 번호. 준비시킬 때마다 1부터 센다. 답을 못 받았으면 백엔드는 같은 묶음을 같은 번호로 다시 보내고, 그사이 생긴 일은 답을 받은 뒤 다음 번호로 보낸다. AI 엔진은 이미 들은 번호의 `events`를 버려 주문과 입장을 두 번 세지 않는다

| `type` | 나머지 칸 |
|---|---|
| `chat` | `id`, `name`, `text`. 이미 올라간 글이라 욕설과 전화번호는 걸러져 있다. 같은 `id`가 다시 오면 버린다. 시험으로 보낸 글의 `id`는 음수이고 아래로 센다 |
| `join` | `count`. 새로 들어온 사람 수 |
| `order` | `productId`. 결제까지 끝난 것만 보낸다. 산 사람은 보내지 않는다 |
| `stock` | `productId`, `options`. 바뀐 상품의 모든 칸을 보낸다 |
| `price` | `productId`, `price`. 준비할 때보다 싸면 할인이라고 알린다 |

- 성공: 200 `{"state": "live", "trouble": null, "news": [...], "preload": ["0f…"]}`. `state`는 `preparing`, `ready`(첫 이야기의 소리까지 있어 켜도 된다), `live`, `ended`(마지막 인사를 마쳤다), `broken` 가운데 하나다. `broken`이면 `trouble`에 까닭이 있고, 백엔드가 30초 뒤에 처음부터 준비시킨다(임시)
- `news`: `seen`보다 뒤에 생긴 것. 모두 `seq`, `type`, `agoMs`(몇 ms 전의 일인지)가 있다. `line`은 `HOST_LINE`의 칸에 `chatIds`(이 문장이 답하는 글의 번호. 답이 여러 문장이면 문장마다 있다)가 더 있고 소리가 주소 대신 `{"key": "0f…", "ms": 2100}`이다. `cut`은 `id`와 `afterMs`, `reply`는 `id`, `to`, `text`, `chatIds`다
- 실패: 404 준비한 적이 없거나 AI 엔진이 다시 켜져 잊었을 때

### DELETE /host/{id} : AI 진행자 멈추기 · 초안
- 방송이 끝났거나 취소됐을 때 부른다. 성공: 204. 없는 방송이어도 같다

### GET /host/sounds/{key} : 만든 소리 받기 · 초안
- 성공: 200 소리 파일(MP3). 만드는 중이면 다 될 때까지 기다린다. 메모리에 80MB까지 두고 오래 안 쓴 것부터 버린다(임시)
- 실패: 404 만든 적이 없거나 버린 소리일 때
- 서버 설정 `HOST_VOICE`로 목소리를 고른다. `supertonic`이면 이 서버의 CPU로 만들고, `fake`이면 흥얼거리는 가짜 소리다. 비우면 소리가 없어 AI 방송이 켜지지 않는다. 말을 쓰는 AI는 `OLLAMA_API_KEY`, `AI_HOST_MODEL`, `AI_HOST_DAILY_USD`가 다 있을 때만 부르고 돈이 나간다. 하나라도 비면 대본의 예시를 돌려 말한다

### /stt-ws : 말소리 보내기 (R-706) · 됨
- 누가: 방송 진행 화면. 웹소켓으로 잇는다. 방송마다 한 연결만 듣고, 새로 이으면 앞의 연결을 닫는다
- 처음 5초 안에 보내는 것: `{"ticket": "..."}`. AI 엔진이 백엔드에 표를 확인하고 받아쓰기를 연 뒤 `{"type": "ready"}`로 답한다
- 그다음 보내는 것: 소리를 0.1초마다 한 조각씩. 16kHz, 16비트(작은 자리부터), 한 채널이라 한 조각은 늘 3,200바이트다. 5초 동안 오지 않으면 닫는다
- 닫을 때의 번호와 화면이 할 일

| 번호 | 까닭 | 화면이 할 일 |
|---|---|---|
| 1008 | 첫 메시지나 소리가 약속과 다르다 | 3초 뒤 새 표를 받아 다시 잇는다 |
| 1011 | 받아쓰기나 백엔드에 닿지 않는다. `STT_MODE`가 꺼져 있어도 같다 | 같음 |
| 4001 | 방송이 끝났거나 전체 감지 설정이 바뀌었다 | 방송이 끝났으면 멈춘다. 감지가 켜져 있으면 새 표로 다시 잇는다 |
| 4002 | 오늘 들을 시간(`STT_DAILY_HOURS`)을 다 썼다 | 알리고 1분마다 다시 잇는다. 자정이 지나면 다시 듣는다 |
| 4003 | 표가 맞지 않는다. 다른 창이 새 표를 받았다 | 이 창에서는 듣지 않는다고 알린다. 저절로 잇지 않고, '여기서 확인하기'를 누르면 새 표를 받아 잇는다 |

- 10초 안에 `ready`가 오지 않으면 화면은 알리고, 3초 뒤 새 표를 받아 다시 잇는다
- 연결이 되든 안 되든 영상과 방송은 그대로다

### POST /internal/speech/check : 표가 맞는지 묻기 (R-706) · 됨
- 누가: AI 엔진만. 백엔드의 주소지만 `/api` 아래가 아니라서 로드밸런서가 보내 주지 않는다
- 보내는 것: `{"ticket": "...", "listening": false}`. 받아쓰기를 열기 전에 한 번 묻는다. 열고 나면 `listening`을 `true`로 바로 한 번, 그 뒤로 5초마다 보낸다. 백엔드는 이것으로 듣는 창이 있는지 안다
- 성공: 200 `{"broadcastId": 1}`
- 실패: 401 `UNAUTHORIZED` 표가 맞지 않거나 옛것일 때, 409 `INVALID_STATE` 방송이 끝났거나 표를 받은 뒤 감지 설정이 바뀌었을 때. 둘 다 받아쓰기를 닫는다

### POST /internal/speech/lines : 들은 말 보내기 (R-706, R-501) · 됨
- 누가: AI 엔진만
- 보내는 것: `{"ticket": "...", "lineId": "<UUID>", "spokenAt": "2026-12-26T11:05:02.300Z", "text": "..."}`. 더 바뀌지 않는 글자만 한 줄씩 온다. `spokenAt`은 그 줄을 말하기 시작한 때다
- 성공: 200 `null`. 백엔드는 자막 원문을 저장하거나 로그에 쓰지 않는다. 기록을 켜고 상품을 소개할 때의 확정 자막은 위험 발언 처리 후 [가려서 처리한다](architecture.md#3-8-주제별-목차를-만든다)
- 목록(`chat/profanity.yml`과 `speech/profanity.yml`)의 말이 있으면 소리를 끄게 하고, 사과하는 말이 있으면 켜게 한다. 바뀌면 보던 모두에게 `SOUND_CHANGED`가, 진행자에게 `SPEECH_WARNINGS_CHANGED`가 간다. 걸린 말과 시각만 저장한다. 말한 글자는 답에도 소식에도 넣지 않는다
- 실패: `check`와 같다
- 답이 없거나 5xx이면 0.5초, 1초, 2초 뒤에 같은 `lineId`로 다시 보낸다. 백엔드는 처리한 번호가 다시 오면 넘어간다. 소리를 끄다 실패하면 5xx로 답하므로, 다시 온 줄로 다시 끈다. 그래도 안 되면 AI 엔진이 `/stt-ws`를 1011로 닫아 화면이 알리게 하고, 보내지 못한 줄은 버린다

### POST /internal/product-qa (R-401) · 됨
- 공식 문답에만 추가로 `qaQuestion`을 보낸다. `label`은 ‘공식 Q&A’, `value`는 공개 답변이다. 일반 문의, 구매자 정보, 내부 번호를 보내지 않는다.
- 백엔드 전용. 전용 Bearer 인증과 `X-Product-QA-Mode` 헤더를 확인한다. 양쪽 모드가 `mock` 또는 `bedrock`으로 같아야 한다.
- 본문 예시는 `{"question":"세탁 방법은?","facts":[{"label":"관리 방법","value":"찬물 손세탁"}]}`이다. 항목은 최대 128개, 본문은 64 KiB 이하다.
- 성공 200의 본문 예시는 `{"rows":[1],"inputTokens":450,"outputTokens":8}`이다. 항목 번호는 1부터 시작하며 중복 없이 0~3개다. 모의 사용량은 둘 다 0이다. 모델이 쓴 답변 문장은 받지 않는다.
- 실패 400은 입력 오류, 403은 내부 인증 실패, 503은 꺼짐 또는 모드 불일치, 502는 모델 호출 또는 결과 검증 실패다.

### POST /internal/timeline (R-206, R-706, R-707) · 초안

백엔드가 AI 엔진에 보내는 내부 REST다. 공통 응답 봉투를 쓰지 않는다. 분석이 꺼졌거나 인증 설정이 없으면 503, Bearer 인증이 틀리면 본문을 읽기 전에 403이다. 잘못된 본문은 400, 외부 호출이나 결과 검증 실패는 502다.

- 입력은 키 참조 번호 `keyId`(UUID), 상품명 목록 `products`, 주제 목록 `topics`, 가린 자막 목록 `lines`와 상품 정보다. 판매자가 선택한 상품이 없는 줄은 보내지 않는다. `automatic`은 거짓이다.
- `assigned`는 발화 당시의 상품 번호를 자막 한 줄에 하나씩 담는다. 예를 들어 `[2,2,1]`이면 첫 두 줄은 2번, 마지막 줄은 1번 설명이다. `current`는 마지막 번호인 1이다. 모델이 목차를 만들 때 상품을 바꿀 수 없다. 이전 엔진의 전환용 `immediate`와 `recentProducts`는 보내지 않는다.
- `context`는 처리한 가린 자막 중 직전 9초 안의 최대 세 줄이다. `background`는 그보다 앞선 참고 자막이다. 두 목록을 순서대로 이을 때는 `background`가 먼저다. 앞말은 외부 모델에 다시 보내지 않는다. 응답 줄 번호는 항상 `lines`만 센다.
- `details`는 상품 순서와 개수가 같은 목록이다. 한 상품은 `{"price":59000,"material":"면","colors":["네이비"],"sizes":["M"]}`처럼 보낸다. 가리기 어려운 상품명은 빈칸으로 두고 소재는 null, 옵션은 빈 목록으로 둔다. 외부 모델에는 이 상세 원문과 키 참조를 보내지 않는다.
- 응답 예시는 `{"target":0,"line":0,"changes":[],"marks":[{"line":3,"product":1,"topic":7}],"inputTokens":720,"outputTokens":45}`다. 줄·상품·주제 번호는 1부터 센다. 시각과 실제 상품 식별자는 백엔드가 요청 순서로 찾는다.
- `changes`는 빈 목록이고 `target`과 `line`은 모두 0이다. 백엔드는 전환·종료 요청이나 `assigned`와 다른 상품이 하나라도 있는 응답을 거부한다. 기존 내부 호출과의 호환을 위해 엔진이 예전 형식을 읽을 수 있지만 판매자 방송은 줄별 지정 방식만 사용한다.

### POST /product-models : 상품 사진을 3D로 복원하기 (R-1002) · 초안
- 보내는 것: `{"images":["<정면>","<측면>","<후면>"]}` 또는 `{"images":["<정면>","<후면>","<왼쪽>","<오른쪽>"]}`. 각 값은 JPEG를 Base64 문자열로 표현한 것이다. 방송 준비에서만 JSON에 `silhouette: true`를 추가한다. 이때는 모델 가중치 없이 사진 윤곽과 색으로 복원한다.
- 성공: 200 `{"model":"<Base64로 표현한 GLB>"}`. 외부 파일이 필요 없는 단일 메시(삼각형의 집합)이며 위치, 법선, 색, 삼각형 번호 순으로 담는다
- 실패: 422 입력을 읽지 못했을 때. 503 모델이 설치되지 않았거나 다른 상품을 만드는 중이거나 결과를 만들지 못했을 때. 요청을 쌓거나 자동으로 다시 보내지 않는다

### POST /presenter-voice : 진행자의 한국어 음성 만들기 (R-1005, R-1008) · 초안
- 보내는 것: 5장 `POST /api/products/presenter-voice`와 같은 대사 한 줄이다. 상품 정보와 방향은 보내지 않는다
- 성공: 200 `{"audio":"<Base64로 표현한 WAV>"}`. 원본은 4MiB 이하의 비압축 16비트 PCM 음성이다. 모노 또는 스테레오이며 표본 주파수는 8~48kHz다
- 실패: 422 대사가 잘못됐을 때. 503 한국어 합성기를 쓸 수 없거나 다른 대사를 읽는 중이거나 합성이 15초를 넘기거나 실패했을 때

## 8. 적는 법

위 3~7장의 알맞은 곳에 API 하나를 한 절로 더한다. 맨 끝에 몰아 적으면 여러 PR이 같은 줄에서 부딪힌다.

```text
### POST /api/orders : 주문하기 (R-803)
- 누가: 로그인한 구매자
- 보내는 것: {"productId": 7, "quantity": 1}
- 성공: 201 {"orderId": 31}
- 실패: 409 OUT_OF_STOCK 재고가 없을 때
- 두 번 눌렀을 때: 주문은 하나만 생기고 같은 답이 온다
```
