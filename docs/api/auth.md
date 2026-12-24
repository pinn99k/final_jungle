# 로그인 API

상태: 초안

작성일: 2026-12-23 · 관련: 이슈 [#95](https://github.com/pinn99k/final_jungle/issues/95), [ADR-0008](../adr/0008-session-cookie-auth.md)

로그인 상태는 `SESSION` 쿠키 하나로 확인한다. 마지막 요청 뒤 12시간이 지나면 로그인이 풀린다. 응답과 에러 코드는 [연동 계약 v0](event-contract-v0.md) 5장의 공통 형식을 따른다.

| 요청 | 보내는 값 | 성공 | 실패 |
|---|---|---|---|
| `POST /api/auth/login` | `email`, `password` (**폼 형식**) | `200` 내 정보 | `401 UNAUTHORIZED` |
| `POST /api/auth/logout` | 없음 | `200`, `data`는 `null` | - |
| `GET /api/auth/me` | 없음 | `200` 내 정보 | `401 UNAUTHORIZED` |

내 정보:
```json
{ "id": 1, "email": "buyer@tcomuse.test", "nickname": "구매자", "role": "BUYER" }
```
- `role`: `BUYER` | `COMPANY` | `SHOWHOST` | `ADMIN`. 회원 한 명은 역할 하나를 가진다.
- 이메일은 대소문자를 가리지 않는다.
- 서버 안에서 로그인한 사용자의 `Principal` 이름은 이메일이 아니라 **회원 ID 숫자 문자열**이다. 개인 알림(`#99`)도 이 값으로 보낸다.

## CSRF 토큰
- 서버가 `XSRF-TOKEN` 쿠키를 준다. `POST`, `PATCH`, `DELETE` 요청에는 그 값을 `X-XSRF-TOKEN` 헤더로 보낸다. 없거나 다르면 `403 FORBIDDEN`이다.
- 토큰은 로그인과 로그아웃 때 바뀐다. 값을 변수에 담아 두지 말고 **보낼 때마다 쿠키에서 읽는다.**
- 쿠키가 아직 없으면 `GET /api/auth/me`를 먼저 부른다. `401`이어도 쿠키는 내려온다. 화면을 처음 열 때와 로그아웃한 뒤가 여기에 해당한다.

```ts
await fetch("/api/auth/login", {
  method: "POST",
  headers: { "X-XSRF-TOKEN": csrfToken },
  body: new URLSearchParams({ email, password }),
});
```

## 역할별 접근 규칙 (백엔드)
기본은 모두 거부다. `SecurityConfig`에 허용 규칙을 추가하지 않은 주소는 비로그인이면 `401`, 로그인했으면 `403`이 나온다.

| 주소 | 허용 |
|---|---|
| `GET /api/health`, 로그인, 로그아웃 | 누구나 |
| `GET /api/auth/me` | 로그인한 회원 |
| `GET /api/broadcasts`, `GET /api/broadcasts/{id}` | 누구나 |
| 방송 만들기, 시작, 종료 ([방송 API](broadcasts.md)) | `SHOWHOST` |
| `/api/admin/**` | `ADMIN` |

- 새 API를 만들 때 `SecurityConfig`에 규칙을 추가하고 역할별 허용·거부를 테스트한다.
- 주소 규칙은 역할만 확인한다. 본인의 주문이나 방송인지는 Service에서 따로 확인한다.

## 테스트 계정
앱을 켤 때 아래 환경변수로 계정을 회원 테이블에 넣는다. 이메일은 뒤에 `@tcomuse.test`가 붙는다.

| 환경변수 | 계정 |
|---|---|
| `TEST_ACCOUNT_PASSWORD` | `showhost`, `buyer`, `company` |
| `TEST_ADMIN_PASSWORD` | `admin` |

- 두 값은 **다르게 정한다.** 같으면 구매자 비밀번호를 아는 사람이 운영자로 로그인할 수 있다.
- 비워 두면 그 계정을 만들지 않는다. 이미 만든 계정은 지워지지 않는다.
- 값을 바꾸고 다시 켜면 비밀번호도 바뀐다.
