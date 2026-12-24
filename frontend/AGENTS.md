# frontend

React 19, TypeScript, Vite, Tailwind. 화면을 맡는다. 공통 규칙은 [루트 AGENTS.md](../AGENTS.md)에 있다.

- 처음 한 번 `npm ci`, 실행은 `npm run dev`, 확인은 http://localhost:5173 (`/api`와 `/ws`는 localhost:8080으로 간다)
- 고친 뒤: `npx prettier --write .`, 검사는 `npx prettier --check . && npm run lint && npm run build`

## 코드

- 서버 호출은 `src/api/`의 함수로 모은다. 화면 컴포넌트에서 직접 부르지 않는다.
- 화면에서 막는 것은 안내일 뿐이다. 권한은 서버가 확인한다.
- 키와 비밀값을 넣지 않는다. 빌드한 파일은 누구나 볼 수 있다.
- 색과 글꼴 토큰은 아직 없다. 디자인을 정하면 `src/index.css`의 `@theme`에 만들고, 그 뒤로는 토큰만 쓴다.
- 클래스 이름을 `bg-${color}`처럼 조립하지 않는다. Tailwind가 찾지 못해 색이 나오지 않는다.
- 좁은 화면에서도 깨지지 않게 만든다. 누르는 곳은 44px 이상으로 한다.
- 화면 이동, 상태 관리, 영상, 차트 같은 큰 라이브러리는 사람이 정한 뒤에 설치한다.
