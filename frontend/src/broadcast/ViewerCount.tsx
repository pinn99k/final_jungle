import { useEffect, useRef, useState } from "react";
import { type Live, useNews } from "../live/useLive";
import { comma } from "../ui/format";

export function ViewerCount({ live }: { live: Live }) {
  const [count, setCount] = useState<number>();
  const timer = useRef<number | undefined>(undefined);
  useNews<{ count: number }>(live, "VIEWER_COUNT", ({ count }) => {
    window.clearTimeout(timer.current);
    setCount(count);
    // 두 차례 동안 집계가 도착하지 않으면 지난 값을 현재 인원처럼 표시하지 않는다.
    timer.current = window.setTimeout(() => setCount(undefined), 10_000);
  });
  useEffect(() => () => window.clearTimeout(timer.current), []);

  if (count === undefined || live.connection !== "open") return null;
  return (
    <span className="pointer-events-none rounded-md bg-white/95 px-2 text-caption-12 font-bold leading-6 whitespace-nowrap text-gray-900 tabular-nums">
      <span className="sr-only">현재 시청자 </span>
      {comma(count)}명
    </span>
  );
}
