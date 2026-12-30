import { useState } from "react";

const DOUBLE_PRESS_MS = 500;

/**
 * 빠르게 두 번 누른 것의 두 번째가 방금 바뀐 화면에 닿는지 본다. 막지 않으면 읽지 못한 채 사거나 취소한다. 화면이 바뀔 때
 * changed를 부른다.
 */
export function useDoublePress() {
  const [guard] = useState(() => {
    let changedAt = -Infinity;
    return {
      changed: () => {
        changedAt = performance.now();
      },
      tooSoon: () => performance.now() - changedAt <= DOUBLE_PRESS_MS,
    };
  });
  return guard;
}

/** 두 번째 누름이 이 화면에서 끝나게 기다린다. */
export const doublePressOver = () =>
  new Promise((done) => setTimeout(done, DOUBLE_PRESS_MS));
