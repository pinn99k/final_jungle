import { useEffect, useRef, useState } from "react";
import { type Live, useNews } from "../live/useLive";

export function useViewerCount(live: Live) {
  const [count, setCount] = useState<number>();
  const timer = useRef<number | undefined>(undefined);
  useNews<{ count: number }>(live, "VIEWER_COUNT", ({ count }) => {
    window.clearTimeout(timer.current);
    setCount(count);
    // 두 차례 동안 집계가 도착하지 않으면 지난 값을 현재 인원처럼 표시하지 않는다.
    timer.current = window.setTimeout(() => setCount(undefined), 10_000);
  });
  useEffect(() => () => window.clearTimeout(timer.current), []);
  // 다시 연결된 직후 첫 집계를 받기 전에는 이전 연결의 숫자를 쓰지 않는다.
  if (live.connection !== "open" && count !== undefined) setCount(undefined);
  return count;
}
