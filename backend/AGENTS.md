# backend

Java 21, Spring Boot 3.5, Gradle, PostgreSQL, Flyway. 업무 규칙과 데이터를 맡는다. 공통 규칙은 [루트 AGENTS.md](../AGENTS.md)에 있다.

- 실행: DB와 Redis를 켠 뒤 `./gradlew bootRun`, 확인은 http://localhost:8080/api/health
- 고친 뒤: `./gradlew spotlessApply`, 검사는 `./gradlew check`
- 서버를 켜서 보는 시험은 `@IntegrationTest`를 달고 `Fixtures`(자료), `Browser`(요청), `LiveSocket`(웹소켓)을 쓴다.
- Docker가 꺼져 있으면 DB와 Redis를 쓰는 테스트는 건너뛴다. 건너뛰었으면 PR에 적는다.

## 코드
- 플로우마다 패키지 하나(`broadcast`, `order`, `chat`)를 쓴다. 본보기는 `broadcast`의 방송 읽기다.
- 답은 `ApiResponse`에 담고, 실패는 `BusinessException(ErrorCode)`을 던진다. 나머지는 공통 처리기가 한다.
- 누구인지는 Controller에서 `CurrentMember`로 받는다. 요청에 적힌 회원 번호와 쿠키를 직접 읽지 않는다. 로그인하지 않아도 되면 `Optional<CurrentMember>`다.
- 새 주소는 `SecurityConfig`에 허용 규칙을 더해야 열린다. 더하지 않으면 401이나 403이다.
- 화면에 먼저 보내는 소식은 `RealtimePublisher`로, 방송에서 일어난 일은 `BroadcastEventStore`로만 남긴다. 방송 시각은 `Broadcast.offsetMsAt`으로 계산한다.
- Controller는 요청과 응답만 맡고 업무 규칙은 Service에 둔다.
- 로그인했는지뿐 아니라 본인 것인지도 Service에서 확인한다. `findById(orderId)`가 아니라 `findByIdAndBuyerId(orderId, loginUserId)`로 찾는다.
- 화면에서 막은 것도 서버에서 다시 확인한다.
- Entity를 응답으로 내보내지 않는다. 응답용 `record`를 쓴다.
- `/api/health`와 상태 확인 포트 8081을 바꾸지 않는다. 로드밸런서와 배포가 쓴다.

## DB를 바꿀 때
- 표와 관계는 사람이 [erd.md](../docs/erd.md)에서 확인한 뒤에 만든다.
- 파일은 `src/main/resources/db/migration/V{YYYYMMDDHHmm}__{영문_설명}.sql`. 예: `V202612281500__create_broadcasts.sql`. 여러 PR의 번호가 겹치지 않게 시각을 쓴다.
- `main`에 들어간 파일은 고치지 않고 새 파일을 더한다.
- 다른 표를 참조하면 그 표의 파일이 `main`에 들어간 뒤 더 늦은 시각으로 만든다.
- 시각은 UTC `TIMESTAMPTZ`로 저장한다.
