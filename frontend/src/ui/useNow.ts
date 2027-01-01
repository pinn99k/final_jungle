import { useEffect, useState } from "react";

/** 화면에 표시할 때만 쓴다. 실제 만료와 종료는 서버가 정한다. */
export function useNow(interval: number | false = 1000) {
  const [now, setNow] = useState(Date.now);
  useEffect(() => {
    if (!interval) return;
    const refresh = () => setNow(Date.now());
    const timer = window.setInterval(refresh, interval);
    document.addEventListener("visibilitychange", refresh);
    return () => {
      window.clearInterval(timer);
      document.removeEventListener("visibilitychange", refresh);
    };
  }, [interval]);
  return now;
}
