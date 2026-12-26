# frontend

React 19, TypeScript, Vite, Tailwind. 화면을 맡는다. 공통 규칙은 [루트 AGENTS.md](../AGENTS.md)에 있다.

- 처음 한 번 `npm ci`, 실행은 `npm run dev`, 확인은 http://localhost:5173 (`/api`와 `/ws`는 localhost:8080으로 간다)
- 고친 뒤: `npx prettier --write .`, 검사는 `npx prettier --check . && npm run lint && npm run build`

## 코드

- 점선 칸(`Todo`)이 플로우마다 만들 자리다. 자기 칸을 지우고 화면을 넣는다. 방송 화면은 `src/broadcast/`의 영상, 상품, 채팅 파일로 나뉘어 있다.
- 새 화면은 `src/pages/`에 만들고 `src/app/App.tsx`에 주소를 한 줄 더한다. 이동은 `src/app/router.tsx`의 `Link`와 `navigate`를 쓴다.
- 읽기는 `useLoad`, 소식 듣기는 `useNews(live, "종류", 할 일)`를 쓴다. 웹소켓은 방송 화면이 하나만 잇고 나눠 쓴다. 따로 잇지 않는다.
- 소식으로 바뀌는 값을 읽을 때는 `useLoad(load, live.listening)`으로 부른다. 듣기 시작한 뒤와 끊겼다 이어진 뒤에 다시 읽어 놓치지 않는다.
- 누구인지는 `useMember()`로 본다. 오른쪽 위에서 고르는 칸은 로그인을 만들 때까지의 임시이고 내 컴퓨터에서만 보인다.
- 서버 호출은 `src/api/`의 함수로 모은다. 화면 컴포넌트에서 직접 부르지 않는다.
- 화면에서 막는 것은 안내일 뿐이다. 권한은 서버가 확인한다.
- 키와 비밀값을 넣지 않는다. 빌드한 파일은 누구나 볼 수 있다.
- 색과 글꼴 토큰은 아직 없다. 디자인을 정하면 `src/index.css`의 `@theme`에 만들고, 그 뒤로는 토큰만 쓴다.
- 클래스 이름을 `bg-${color}`처럼 조립하지 않는다. Tailwind가 찾지 못해 색이 나오지 않는다.
- 좁은 화면에서도 깨지지 않게 만든다. 누르는 곳은 44px 이상으로 한다.
- 화면 이동, 상태 관리, 영상, 차트 같은 큰 라이브러리는 사람이 정한 뒤에 설치한다.
