const WON = new Intl.NumberFormat("ko-KR");
const KST = new Intl.DateTimeFormat("ko-KR", {
  timeZone: "Asia/Seoul",
  month: "long",
  day: "numeric",
  hour: "numeric",
  minute: "2-digit",
});

/** 90000 → "90,000원" */
export const won = (amount: number) => `${WON.format(amount)}원`;

/** 0을 하나 빠뜨린 것이 눈에 띄게 말로 읽는다. 90000 → "9만 원", 12900 → "1만 2,900원" */
export function wonInWords(amount: number) {
  const man = Math.floor(amount / 10_000);
  const rest = amount % 10_000;
  return `${[
    man && `${WON.format(man)}만`,
    rest && (rest % 1_000 ? WON.format(rest) : `${rest / 1_000}천`),
  ]
    .filter(Boolean)
    .join(" ")}${rest % 1_000 ? "" : " "}원`;
}

/** 보는 사람이 어디에 있든 한국 시각으로. "12월 26일 오후 8:00" */
export const koreanTime = (iso: string) => KST.format(new Date(iso));

const KST_DATE = new Intl.DateTimeFormat("ko-KR", {
  timeZone: "Asia/Seoul",
  dateStyle: "long",
});

/** 시각이 있는 값을 한국 날짜로 읽는다. */
export const koreanFullDate = (iso: string) => KST_DATE.format(new Date(iso));

const KST_CLOCK = new Intl.DateTimeFormat("ko-KR", {
  timeZone: "Asia/Seoul",
  hour: "numeric",
  minute: "2-digit",
});

/** 곧 다가올 시각이라 날짜를 뺀다. "오후 8:00" */
export const koreanClock = (iso: string) => KST_CLOCK.format(new Date(iso));

const KOREAN_DATE = new Intl.DateTimeFormat("ko-KR", {
  timeZone: "Asia/Seoul",
  month: "long",
  day: "numeric",
});

/** 언제인지 날짜만 알면 될 때. "1월 2일" */
export const koreanDate = (iso: string) => KOREAN_DATE.format(new Date(iso));

const KOREAN_DAY = new Intl.DateTimeFormat("ko-KR", {
  timeZone: "UTC",
  year: "numeric",
  month: "long",
  day: "numeric",
  weekday: "long",
});

/** 시각이 없는 날짜. "2027-01-15" → "2027년 1월 15일 금요일" */
export const koreanDay = (date: string) => KOREAN_DAY.format(new Date(date));

const KST_INPUT = new Intl.DateTimeFormat("sv-SE", {
  timeZone: "Asia/Seoul",
  dateStyle: "short",
  timeStyle: "short",
});

/** 날짜와 시각을 고르는 칸에 넣을 한국 시각. "2026-12-29T14:30" */
export const toKoreanInput = (time: Date) =>
  KST_INPUT.format(time).replace(" ", "T");

/** 그 칸에서 고른 한국 시각을 서버에 보낼 모양으로. */
export const fromKoreanInput = (value: string) =>
  new Date(`${value}+09:00`).toISOString();

/** 방송을 시작한 뒤 지난 시간. 200000 → "3:20" */
export function elapsed(offsetMs: number) {
  const seconds = Math.floor(offsetMs / 1000);
  const two = (value: number) => String(value).padStart(2, "0");
  const hours = Math.floor(seconds / 3600);
  const minutes = Math.floor(seconds / 60) % 60;
  return hours > 0
    ? `${hours}:${two(minutes)}:${two(seconds % 60)}`
    : `${minutes}:${two(seconds % 60)}`;
}

export function elapsedRange(startMs: number, endMs: number) {
  const start = elapsed(startMs);
  const end = elapsed(endMs);
  if (start !== end || startMs === endMs) return start + " ~ " + end;

  const fraction = (ms: number) => String(ms % 1000).padStart(3, "0");
  return `${start}.${fraction(startMs)} ~ ${end}.${fraction(endMs)}`;
}

/** 1234 → "1,234" */
export const comma = (value: number) => WON.format(value);
