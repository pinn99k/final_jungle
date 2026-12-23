# 방송 기본 API

상태: 초안  
관련: [#92](https://github.com/pinn99k/final_jungle/issues/92) · 공통 응답과 에러 코드는 [앱 간 연동 계약 v0](event-contract-v0.md) 5장을 따른다.

| 요청 | 하는 일 | 권한 |
|---|---|---|
| `POST /api/broadcasts` | 방송을 만든다. 만든 사람이 쇼호스트가 된다. `201` | 로그인 |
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
- 순서에 맞지 않는 시작·종료는 `409 INVALID_STATE`, 다른 사람의 방송이면 `403 FORBIDDEN`이다.
- `categoryCode`는 12/30까지 항상 `COSMETICS`다. 판정 기준을 카테고리별로 바꿀 때 쓰려고 미리 두었다.
- 상품 목록과 쇼호스트 이름은 아직 없다. 상품(`#96`)과 회원(`#95`)이 생기면 더한다.

## 로그인(#95) 전의 임시 사용자

로컬에서는 `X-Dev-Member-Id: 1` 헤더의 숫자를 회원 ID로 쓴다. 운영에서는 이 헤더를 읽지 않고 로그인이 필요한 요청을 모두 `401`로 거부한다. `#95`에서 `CurrentMember` 구현을 세션에서 읽는 것으로 바꾸고 이 절을 지운다.

로컬에서 앱을 켜면 회원 1이 쇼호스트인 시연용 방송 1개가 들어 있다.
