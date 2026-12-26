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

/** 보는 사람이 어디에 있든 한국 시각으로. "12월 26일 오후 8:00" */
export const koreanTime = (iso: string) => KST.format(new Date(iso));

const KST_AHEAD_MS = 9 * 60 * 60 * 1000;

/** 날짜와 시각을 고르는 칸에 넣는 한국 시각. "2026-12-26T20:00" */
export const koreanInput = (date: Date) =>
  new Date(date.getTime() + KST_AHEAD_MS).toISOString().slice(0, 16);

/** 고른 한국 시각을 서버에 보낼 UTC로. 보는 사람의 컴퓨터가 다른 나라 시각이어도 같다. */
export const fromKoreanInput = (value: string) =>
  new Date(`${value}:00+09:00`).toISOString();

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
