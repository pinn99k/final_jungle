import { useLocation } from "react-router";

/**
 * 지금 보는 주소. 로그인 화면에 `state`로 넘기면 로그인하고 여기로 돌아온다. 주소창이 아니라 방문 기록에 담기므로 남이 만든
 * 링크로 엉뚱한 곳에 보낼 수 없다.
 */
export function useFromHere() {
  const { pathname, search, state } = useLocation();
  // 로그인 화면에서 또 누르면 돌아갈 곳이 로그인 화면이 되므로 앞에서 받은 것을 그대로 넘긴다.
  if (pathname === "/login") return state;
  return { from: pathname + search };
}
