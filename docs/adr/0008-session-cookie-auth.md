# 0008. REST와 STOMP 인증은 세션 쿠키 하나로 처리한다

상태: 제안
날짜: 2026-12-22
결정한 사람: 김민기 (강민구 공동 결정 항목, 합의 대기)
관련: [decisions.md](../product/decisions.md) T12 (전제 P04·T11, 연관 T18·T19·T20), [TCOMUSE 기획안](../product/plan.md) §2·§4·§6

## 한 줄 요약
프론트와 API를 같은 도메인에 두고, 로그인 상태는 Redis에 저장한 세션으로 관리한다. 브라우저는 세션 쿠키 하나로 REST와 WebSocket(`/ws`)을 모두 인증받는다.

## 맥락
TCOMUSE는 통신 방식이 둘이다.
- **REST**: 로그인, 상품 조회, 주문처럼 요청할 때마다 응답을 받는 기능
- **STOMP(WebSocket)**: 채팅, 쇼호스트 경고, 구매자 정정 안내처럼 서버가 먼저 보내는 기능

두 통신 모두 "누구인가"와 "4역할(`BUYER`·`COMPANY`·`SHOWHOST`·`ADMIN`) 중 무엇을 할 수 있는가"를 확인해야 한다. 확인이 빠지면 다른 방송의 쇼호스트 경고를 보거나, 시청자가 가짜 경고를 보낼 수 있다.

브라우저는 WebSocket 연결 요청에 `Authorization` 헤더를 직접 넣을 수 없다. 그래서 REST 인증 방식을 무엇으로 고르느냐에 따라 STOMP 인증 구현이 달라진다.

### 제약
- MVP 1차 발표 12/30까지 8일 남았다.
- 프론트와 백엔드 API는 도메인을 나누지 않는다.
- 현재 범위는 웹이다. 네이티브 앱은 범위에 없고, 소셜 로그인은 제외 항목이다.
- 동시 연결 목표는 5,000명 또는 1만 명이고(T20에서 확정), 백엔드가 여러 대가 될 수 있다.

## 판단 기준
1. 12/30까지 REST와 STOMP 인증을 모두 만들 수 있는가
2. 제재나 권한 변경을 바로 반영할 수 있는가
3. 백엔드가 여러 대여도 동작하는가

## 선택지

### A. 세션 쿠키 + Redis (선택)
- 어떻게 동작하나: 로그인하면 서버가 세션을 Redis에 저장하고 세션 ID를 쿠키로 준다. 브라우저가 REST 요청과 `/ws` 연결 요청에 쿠키를 자동으로 보낸다. Spring은 연결 때 확인한 사용자를 이후 STOMP 메시지에 연결한다.
- 장점: STOMP용 인증 코드를 따로 만들지 않는다. 세션을 지우면 로그인이 바로 풀린다. `HttpOnly` 쿠키라 JavaScript가 세션 ID를 읽을 수 없다.
- 단점: CSRF 방어가 필요하다. Redis가 멈추면 로그인 상태를 확인할 수 없다.
- 비용·난이도: 낮음.

### B. JWT (`Authorization: Bearer`)
- 어떻게 동작하나: 로그인하면 서버가 서명한 토큰을 준다. REST는 헤더로 보내고, STOMP는 연결 후 `CONNECT` 프레임에 넣어 `ChannelInterceptor`에서 검증한다.
- 장점: 공유 저장소 없이 여러 서버가 검증할 수 있다. 프론트와 API의 도메인이 달라도 쿠키 제한을 받지 않는다.
- 단점: STOMP 인증 코드, 토큰 재발급, 브라우저 안 토큰 보관 방식을 직접 만들어야 한다. 이미 발급한 토큰을 바로 막으려면 차단 목록 같은 저장소가 다시 필요하다.
- 비용·난이도: 중간.

### 비교
| 기준 | A. 세션 쿠키 + Redis | B. JWT |
|---|---|---|
| 12/30까지 REST·STOMP 인증 | 쉬움 | 추가 구현 필요 |
| 제재·권한 변경 즉시 반영 | 세션 삭제 | 차단 목록 등 추가 장치 필요 |
| 백엔드 여러 대 | 가능 (Redis 공유) | 가능 (공유 저장소 불필요) |
| 프론트·API 도메인이 다를 때 | 불리 (쿠키 차단 위험) | 유리 |

## 결정
A를 고른다. JWT의 큰 장점은 도메인이 다르거나 네이티브 앱이 있을 때 나오는데, 우리는 둘 다 해당하지 않는다. 반면 STOMP 인증이 단순하고 제재를 바로 반영할 수 있다는 세션의 장점은 우리 서비스에 그대로 쓰인다.

- B가 탈락한 이유: 8일 안에 STOMP 인증과 토큰 재발급까지 만들어야 하고, 즉시 차단을 위해 결국 서버 저장소가 필요해진다.

### 세부 규칙
- **주소**: 도메인 하나에서 경로로 나눈다. `/` → 프론트, `/api` → REST, `/ws` → STOMP. 실제 배치는 T19에서 정한다.
- **세션 저장**: Spring Session + Redis. 세션 종료 때 WebSocket도 끊으려면 세션 이벤트가 필요하므로 이벤트를 지원하는 저장소 설정(`enableIndexingAndEvents = true`)을 쓴다.
- **쿠키**: `HttpOnly; Secure; SameSite=Lax`.
- **CSRF**: 끄지 않는다. REST의 변경 요청과 STOMP `CONNECT`에 CSRF 토큰을 보낸다.
- **허용 출처**: `/ws`는 서비스 도메인에서 온 연결만 받는다.
- **즉시 차단**: 역할 변경이나 계정 정지 때는 해당 사용자의 세션을 모두 지운다. 채팅 제한은 로그인을 유지한 채 메시지를 처리할 때마다 확인한다.

### 4역할 권한 확인 (안)
기본은 모두 거부하고 필요한 것만 연다. 정확한 경로는 T18에서 정한다.

| 동작 | 허용 대상 |
|---|---|
| 상품 등록, 방송 의뢰, 쇼호스트 선정 | `COMPANY` + 본인 소유 확인 |
| 마켓 지원 | `SHOWHOST` |
| 쇼호스트 경고 수신 | 구독은 로그인 본인, 전송할 때 서버가 해당 방송 진행자인지 확인 |
| 채팅 전송 | 로그인 사용자 + 채팅 제한 여부 확인 |
| 개인 정정 안내 구독 | 본인 |
| 관제 구독, 사건·제재 승인 | `ADMIN` |
| 클라이언트가 `/topic`·`/queue`로 직접 전송 | 모두 거부 |

- 역할만으로는 다른 사람의 방송이나 주문을 막지 못한다. 소유 여부는 서비스 코드에서 함께 확인한다.
- 비로그인 사용자의 방송 시청과 채팅 읽기는 허용한다. QR 시연에서 바로 들어오게 하기 위해서다 (2026-12-22 민구 제안, 민기·우진 확인 필요). 채팅 전송·구매·개인 알림은 로그인이 필요하다.

## 트레이드오프
- 로그인이 Redis에 의존한다. Redis가 멈추면 AI 장애 때와 달리 로그인이 필요한 주문도 영향을 받는다.
- 로그인한 REST 요청마다 Redis 조회가 추가된다.
- CSRF 토큰 처리를 프론트와 백엔드가 함께 구현해야 한다.
- 나중에 네이티브 앱이나 다른 도메인의 클라이언트를 붙이려면 인증 방식을 추가해야 한다.

## 검증
- 로그인 후 추가 인증 없이 `/ws`에 연결되고, 비로그인 상태로는 채팅을 보낼 수 없다.
- 4역할별로 위 표의 허용·거부를 자동 테스트로 확인한다. `/topic` 직접 전송은 반드시 거부돼야 하고, 다른 방송의 쇼호스트 경고는 전달되지 않아야 한다.
- CSRF 토큰이 없는 변경 요청과 `CONNECT`가 거부된다.
- 사용자의 세션을 지우면 다음 REST 요청이 `401`이 되고 열린 WebSocket이 끊긴다. 끊기기까지 걸린 시간을 잰다.
- 백엔드 2대에서 한쪽에 로그인한 세션이 다른 쪽에서도 동작한다.
- 채팅만 계속 보내도 로그인이 유지되는지, 시청만 할 때는 언제 만료되는지 확인한다.

## 다시 볼 조건
- T19에서 프론트와 API가 서로 다른 도메인으로 바뀌면 JWT를 다시 검토한다.
- 네이티브 앱이 범위에 들어오면 다시 검토한다.
- 부하 테스트(T21)에서 세션 조회가 병목으로 확인되면 다시 검토한다.

## 참고
- [Spring: STOMP 인증](https://docs.spring.io/spring-framework/reference/web/websocket/stomp/authentication.html)
- [Spring: STOMP 토큰 인증](https://docs.spring.io/spring-framework/reference/web/websocket/stomp/authentication-token-based.html)
- [Spring Security: WebSocket 보안](https://docs.spring.io/spring-security/reference/servlet/integrations/websocket.html)
- [Spring Security: CSRF](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html)
- [Spring Session: WebSocket 연동](https://docs.spring.io/spring-session/reference/web-socket.html)
- [Spring Session: Redis 저장소와 세션 이벤트](https://docs.spring.io/spring-session/reference/api.html)
