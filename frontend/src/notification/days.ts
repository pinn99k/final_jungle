import type { Notification } from "../api/notifications";

const calendar = new Intl.DateTimeFormat("sv-SE", {
  timeZone: "Asia/Seoul",
  year: "numeric",
  month: "2-digit",
  day: "2-digit",
});

/** 페이지 경계가 날짜 경계와 다르다. 원래 순서와 읽음 상태는 건드리지 않는다. */
export function byDay(rows: Notification[], now: number) {
  const today = calendar.format(now);
  const yesterday = calendar.format(now - 86400000);
  const days = new Map<string, Notification[]>();
  for (const row of rows) {
    const date = calendar.format(Date.parse(row.createdAt));
    const values = days.get(date);
    if (values) values.push(row);
    else days.set(date, [row]);
  }
  return [...days].map(([date, items]) => ({
    date,
    items,
    label: date === today ? "오늘" : date === yesterday ? "어제" : undefined,
  }));
}
