import { useLocation } from "react-router";

/**
 * 지금 보는 주소. 로그인 화면에 `state`로 넘기면 로그인하고 여기로 돌아온다. 주소창에 적지 않고 방문 기록에 담아,
 * 남이 만든 링크가 돌아갈 곳을 정하지 못하게 한다.
 */
export function useFromHere() {
  const { pathname, search, state } = useLocation();
  // 로그인이나 가입 화면에서 누르면 돌아갈 곳이 그 화면이 되므로 앞에서 받은 것을 그대로 넘긴다.
  if (pathname === "/login" || pathname === "/signup") return state;
  return { from: pathname + search };
}
