# 방송 기본 API

상태: 초안  
관련: [#92](https://github.com/pinn99k/final_jungle/issues/92) · 공통 응답과 에러 코드는 [앱 간 연동 계약 v0](event-contract-v0.md) 5장을 따른다.

| 요청 | 하는 일 | 권한 |
|---|---|---|
| `POST /api/broadcasts` | 방송을 만든다. 만든 쇼호스트가 진행자가 된다. `201` | `SHOWHOST` |
| `GET /api/broadcasts?status=LIVE` | 최근에 만든 순서로 최대 100개. `status`를 빼면 전체 | 누구나 |
| `GET /api/broadcasts/{id}` | 방송 하나 | 누구나 |
| `POST /api/broadcasts/{id}/start` | `SCHEDULED → LIVE` | 그 방송의 쇼호스트 |
| `POST /api/broadcasts/{id}/end` | `LIVE → ENDED` | 그 방송의 쇼호스트 |

- 만들기 요청: `{"title": "수분 앰플 방송"}` (필수, 100자까지)
- 응답 `data` (목록은 이 모양의 배열):

```json
{
  "id": 42,
  "title": "수분 앰플 방송",
  "categoryCode": "COSMETICS",
  "hostId": 7,
  "status": "LIVE",
  "startedAt": "2026-12-22T04:20:00.120Z",
  "endedAt": null
}
```

- 시작 전(`SCHEDULED`) 방송도 누구나 볼 수 있다. 홈에서 미리 알리기 위해서다. 시작 예정 시각은 아직 없다.
- 순서에 맞지 않는 시작·종료는 `409 INVALID_STATE`다.
- `categoryCode`는 12/30까지 항상 `COSMETICS`다. 판정 기준을 카테고리별로 바꿀 때 쓰려고 미리 두었다.
- 상품 목록과 쇼호스트 이름은 아직 없다. 상품(`#96`)이 생기면 함께 더한다.

## 권한 확인
역할은 `SecurityConfig`가, 자기 방송인지는 `BroadcastService`가 확인한다. 로그인하지 않았으면 `401 UNAUTHORIZED`, 쇼호스트가 아니거나 다른 사람의 방송이면 `403 FORBIDDEN`이다. `POST`에는 CSRF 토큰이 필요하다([로그인 API](auth.md)).

로컬에서 빈 DB로 앱을 켜면 테스트 계정 `showhost`가 진행하는 시연용 방송 1개가 들어 있다.
