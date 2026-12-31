import { useLayoutEffect, useRef } from "react";

const DOUBLE_PRESS_MS = 500;

/**
 * 같은 자리의 버튼이 단계마다 바뀌는 창에 쓴다. 빠르게 두 번 누른 것의 두 번째가 방금 바뀐 버튼에 닿아 보지 않은 것까지
 * 넘어가거나 같은 것을 두 번 보내지 않게 한다. 단계가 바뀌면 제목에 초점을 두어 읽어 주고, 누르고 있던 Enter도 이어지지 않는다.
 */
export function useStepPress(step: unknown) {
  const title = useRef<HTMLHeadingElement>(null);
  const pressedAt = useRef(0);

  // 다 그려진 뒤에 재면 그 사이에 누른 것이 지나간다. 그래서 화면에 나타나기 전에 잰다.
  useLayoutEffect(() => {
    pressedAt.current = performance.now();
    title.current?.focus();
  }, [step]);

  const press = (act: () => void) => () => {
    if (performance.now() - pressedAt.current <= DOUBLE_PRESS_MS) return;
    pressedAt.current = performance.now();
    act();
  };
  return { title, press };
}
