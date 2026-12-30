import { useEffect, useState } from "react";
import { toKoreanInput } from "../ui/format.ts";

const CHECK_MS = 5_000;

/** 지금부터 lead분 뒤. 시각을 고르는 칸의 min에 넣는 모양이다. */
export const earliestStart = (now: number, leadMinutes: number) =>
  toKoreanInput(new Date(now + leadMinutes * 60_000));

/** 1440 → "24시간" */
export const leadText = (minutes: number) =>
  minutes % 60 === 0 ? `${minutes / 60}시간` : `${minutes}분`;

/** 지금(밀리초). 화면을 열어 둔 사이에도 고를 수 있는 시각이 밀리므로 되풀이해 본다. */
export function useNow() {
  const [now, setNow] = useState(Date.now);
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), CHECK_MS);
    return () => clearInterval(timer);
  }, []);
  return now;
}
