import type { BroadcastReport } from "../api/broadcasts";

type Source = Pick<
  BroadcastReport,
  "trend" | "peak" | "durationMs" | "timeline"
>;
type Interval = {
  startMs: number;
  endMs: number;
  peakCount: number | null;
  orderCount: number;
  introductions: { offsetMs: number; productName: string }[];
};

export function reportTrend(
  { trend, peak, durationMs, timeline }: Source,
  minutes: 1 | 5,
) {
  const width = minutes * 60_000;
  const intervals: Interval[] = [];
  let index = 0;
  let current = 0;
  for (let startMs = 0; startMs < durationMs; startMs += width) {
    const endMs = Math.min(startMs + width, durationMs);
    // 경계에서 인원이 줄었으면 직전 구간의 높은 수를 새 구간에 넣지 않는다.
    if (trend[index]?.offsetMs === startMs) current = trend[index++].count;
    let highest = current;
    while (index < trend.length && trend[index].offsetMs < endMs) {
      current = trend[index++].count;
      highest = Math.max(highest, current);
    }
    intervals.push({
      startMs,
      endMs,
      peakCount: peak && trend.length ? highest : null,
      orderCount: 0,
      introductions: [],
    });
  }

  // 종료와 같은 시각의 구매는 시간순 기록에서도 종료보다 먼저 온다.
  const intervalAt = (ms: number) =>
    intervals[Math.min(Math.floor(ms / width), intervals.length - 1)];
  let afterEndOrders = 0;
  for (const entry of timeline) {
    if (entry.offsetMs > durationMs) {
      if (entry.type === "PURCHASED") afterEndOrders++;
      continue;
    }
    const interval = intervalAt(entry.offsetMs);
    if (!interval) continue;
    if (entry.type === "PURCHASED") interval.orderCount++;
    if (entry.type === "PRODUCT_CHANGED" && entry.productName !== null) {
      interval.introductions.push({
        offsetMs: entry.offsetMs,
        productName: entry.productName,
      });
    }
  }
  return { intervals, intervalAt, afterEndOrders };
}

// 커서를 옮길 때마다 긴 방송의 변화 기록을 처음부터 읽지 않는다.
export function viewersAt(trend: Source["trend"], at: number) {
  if (!trend.length) return null;
  let low = 0;
  let high = trend.length;
  while (low < high) {
    const mid = Math.floor((low + high) / 2);
    if (trend[mid].offsetMs <= at) low = mid + 1;
    else high = mid;
  }
  return trend[low - 1]?.count ?? 0;
}
