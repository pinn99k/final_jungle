# TCOMUSE 프론트

규칙과 화면 목록은 [프론트 스펙](../docs/conventions/frontend.md)에 있다.

| 할 일              | 명령                                                        |
| ------------------ | ----------------------------------------------------------- |
| 처음 한 번         | `npm ci`                                                    |
| 백엔드와 함께 실행 | `npm run dev` (`/api`, `/ws`는 `localhost:8080`으로 보낸다) |
| 예시 데이터로 실행 | `npm run dev:sample`                                        |
| 올리기 전 검사     | `npx prettier --check . && npm run lint && npm run build`   |
