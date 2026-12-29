import { useCallback, useState } from "react";

let last: boolean | undefined;

/** 예고편을 멈췄는가. 실제 방송이 켜지고 끝나며 모의 방송의 자리가 바뀌어도 멈춘 것은 멈춘 채로 둔다. */
export function usePreviewPaused() {
  const [paused, setPaused] = useState(
    () => last ?? matchMedia("(prefers-reduced-motion: reduce)").matches,
  );
  const change = useCallback((next: boolean) => {
    last = next;
    setPaused(next);
  }, []);
  return [paused, change] as const;
}
