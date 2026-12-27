# frontend

React 19, TypeScript, Vite, Tailwind, React Router, TanStack Query. 화면을 맡는다. 공통 규칙은 [루트 AGENTS.md](../AGENTS.md)에 있다.

- 처음 한 번 `npm ci`, 실행은 `npm run dev`, 확인은 http://localhost:5173 (`/api`와 `/ws`는 localhost:8080으로 간다)
- 고친 뒤: `npx prettier --write .`, 검사는 `npx prettier --check . && npm run lint && npm run build`

## 코드

- 점선 칸(`Todo`)이 플로우마다 만들 자리다. 자기 칸을 지우고 화면을 넣는다. 방송 화면은 `src/broadcast/`의 영상, 상품, 채팅 파일로 나뉘어 있다.
- 새 화면은 `src/pages/`에 만들고 `src/app/App.tsx`에 주소를 한 줄 더한다. 이동은 `react-router`의 `Link`와 `useNavigate`를 쓴다.
- 읽기는 `src/api/queries.ts`에 이름표(`queryKey`)와 함께 적고 `useQuery`로 부른다. 바꾼 뒤에는 `invalidateQueries`로 그 이름표를 다시 읽는다.
- 저절로 다시 읽기는 꺼 두었다. 필요한 화면에서만 켠다(본보기 `LiveBroadcasts`). 다시 읽기가 실패해도 앞의 `data`가 남으니 `error`보다 `data`를 먼저 본다.
- 보관해 둔 옛 값으로 일하면 안 되는 화면은 `isFetchedAfterMount`를 기다린다(본보기 `StudioBroadcastPage`).
- 소식 듣기는 `useNews(live, "종류", 할 일)`를 쓴다. 웹소켓은 방송 화면이 하나만 잇고 나눠 쓴다. 따로 잇지 않는다.
- 소식으로 바뀌는 값을 읽을 때는 `useReadAgain(live, queryKey)`을 함께 부른다. 듣기 시작한 뒤와 끊겼다 이어진 뒤에 다시 읽어 놓치지 않는다.
- 누구인지는 `useMember()`로 본다.
- 서버 호출은 `src/api/`의 함수로 모은다. 화면 컴포넌트에서 직접 부르지 않는다. CSRF 토큰은 `client.ts`가 붙인다.
- 화면에서 막는 것은 안내일 뿐이다. 권한은 서버가 확인한다.
- 키와 비밀값을 넣지 않는다. 빌드한 파일은 누구나 볼 수 있다.
- 화면을 만들거나 고치기 전에 [디자인 가이드](../docs/design.md)의 1장, 2장, 7장의 해당 화면, 8장의 쓸 부품과 디자인 스킬 [impeccable](../.agents/skills/impeccable/SKILL.md)을 읽는다. 스킬과 가이드가 다르면 가이드를 따른다.
- 색과 글자는 `src/index.css`의 `@theme`에 등록한 이름만 쓴다. `neutral` 색을 새로 쓰지 않는다. 값을 바꾸면 디자인 가이드의 표도 함께 고친다.
- 클래스 이름을 `bg-${color}`처럼 조립하지 않는다. Tailwind가 찾지 못해 색이 나오지 않는다.
- 좁은 화면에서도 깨지지 않게 만든다. 누르는 곳은 44px 이상으로 한다.
- 화면 이동, 상태 관리, 영상, 차트 같은 큰 라이브러리는 사람이 정한 뒤에 설치한다.
