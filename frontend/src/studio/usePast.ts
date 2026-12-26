import { useEffect, useState } from "react";

const CHECK_MS = 5_000;

/** 그 시각(밀리초)이 지났는지. 정해진 시각이 없으면 늘 거짓이다. */
export function usePast(at: number | null) {
  const [now, setNow] = useState(Date.now);

  // 한 번만 울리는 타이머는 컴퓨터가 잠든 동안 멈춰 그만큼 늦는다. 시계를 되풀이해 본다.
  useEffect(() => {
    if (at === null) return;
    const timer = setInterval(() => setNow(Date.now()), CHECK_MS);
    return () => clearInterval(timer);
  }, [at]);

  return at !== null && now >= at;
}
