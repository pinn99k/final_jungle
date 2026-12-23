const format = new Intl.DateTimeFormat("ko-KR", {
  timeZone: "Asia/Seoul",
  month: "long",
  day: "numeric",
  weekday: "short",
  hour: "2-digit",
  minute: "2-digit",
  hourCycle: "h23",
});

/** "12월 28일 (월) 19:00" */
export const dateTime = (iso: string) => format.format(new Date(iso));

/** 먼저 시작하는 것이 앞에 온다. */
export const byStartsAt = (a: { startsAt: string }, b: { startsAt: string }) =>
  Date.parse(a.startsAt) - Date.parse(b.startsAt);

/** 날짜 입력칸의 값은 보는 사람의 위치와 상관없이 한국 시각으로 읽는다. */
export const fromDateInput = (value: string) => `${value}:00+09:00`;
