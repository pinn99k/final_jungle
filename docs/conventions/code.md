# 코딩 스탠다드

상태: 초안

포맷과 린트는 도구가 정한다. 이 문서에는 도구가 못 잡는 핵심 규칙만 적는다.  
테스트 규칙과 코드 PR 세부 체크리스트는 `12/30` MVP 1차 이후 반복된 실수를 보고 추가한다.

| 폴더 | 자동 정리 | 검사 (CI 동일) |
|---|---|---|
| `backend/` | `./gradlew spotlessApply` | `./gradlew check` |
| `frontend/` | `npx prettier --write .` | `npx prettier --check . && npm run lint && npm run build` |
| `ai-engine/` | `ruff format . && ruff check --fix .` | `pip install -r requirements.txt`(처음 한 번) 뒤 `ruff format --check . && ruff check . && python -m unittest discover -s tests` |

## 공통
- **C1** 키와 비밀번호는 코드와 로그에 남기지 않는다.
- **C2** 외부 호출(LLM, STT, AWS)에는 타임아웃과 실패했을 때의 동작을 정한다.
- **C3** 예외를 잡고 조용히 넘기지 않는다. 처리하거나 로그를 남긴다.
- **C4** 주석은 한국어로, 코드만 봐서는 알 수 없는 이유와 제약만 적는다. 코드를 바꾸면 관련 주석도 같이 고치거나 지운다.

## Java (`backend/`) — 민기 확인 완료
- **J1** Controller는 요청과 응답만 맡고, 업무 규칙은 Service에 둔다.
- **J2** 역할뿐 아니라 본인 것인지도 Service에서 확인한다. ([ADR-0008](../adr/0008-session-cookie-auth.md))
- **J3** Entity를 API 응답으로 그대로 내보내지 않는다. 응답용 `record`를 쓴다.

```java
// J2 나쁜 예: 로그인만 했으면 남의 주문도 취소할 수 있다
orders.findById(orderId).orElseThrow().cancel();

// J2 좋은 예: 본인 주문만 찾는다
orders.findByIdAndBuyerId(orderId, loginUserId).orElseThrow().cancel();
```

## TypeScript · React (`frontend/`) — 민구 확인 완료
도구, 화면 목록, 데이터 규칙은 [프론트 스펙](frontend.md)을 따른다.

- **R1** 서버 호출은 API 함수로 모은다. 화면 컴포넌트에 직접 쓰지 않는다.

## Python (`ai-engine/`) — 도영 확인 대기
- **P1** 함수의 입력과 출력에 타입을 적는다.
- **P2** PostgreSQL에 직접 접속하지 않는다. ([ADR-0005](../adr/0005-tech-stack-and-repo-layout.md))
