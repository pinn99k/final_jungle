import assert from "node:assert/strict";
import { test } from "node:test";
import type { ReportEntry } from "../api/broadcasts.ts";
import { elapsedRange } from "../ui/format.ts";
import { reportTrend, trendAxis, viewersAt } from "./reportTrend.ts";

const peak = { offsetMs: 50_000, count: 40 };
const source = {
  durationMs: 310_000,
  trend: [
    { offsetMs: 10_000, count: 10 },
    peak,
    { offsetMs: 60_000, count: 7 },
    { offsetMs: 310_000, count: 0 },
  ],
  peak,
  timeline: [] as ReportEntry[],
};
const order = (offsetMs: number): ReportEntry => ({
  type: "PURCHASED",
  offsetMs,
  productName: "코트, 니트",
  amount: 90_000,
});
const change = (offsetMs: number, productName: string | null): ReportEntry => ({
  type: "PRODUCT_CHANGED",
  offsetMs,
  productName,
});

test("T-300-1 경계의 감소와 다음 구간까지 유지된 인원을 구분한다", () => {
  const one = reportTrend(source, 1);
  assert.deepEqual(
    one.intervals.map((i) => i.peakCount),
    [40, 7, 7, 7, 7, 7],
  );
  assert.equal(one.intervalAt(59_999).peakCount, 40);
  assert.equal(one.intervalAt(60_000).peakCount, 7);
  const five = reportTrend(source, 5);
  assert.deepEqual(
    five.intervals.map((i) => i.peakCount),
    [40, 7],
  );
  assert.equal(five.intervalAt(310_000).endMs, 310_000);
  assert.equal(five.intervalAt(peak.offsetMs).peakCount, peak.count);
  assert.equal(viewersAt(source.trend, 49_999), 10);
  assert.equal(viewersAt(source.trend, 50_000), 40);
  assert.equal(viewersAt(source.trend, 60_000), 7);
});

test("T-300-1 첫 입장 전과 마지막 퇴장 뒤의 0명은 기록 없음과 다르다", () => {
  const peak = { offsetMs: 120_000, count: 1 };
  const trend = [peak, { offsetMs: 121_000, count: 0 }];
  const { intervals } = reportTrend({ ...source, peak, trend }, 1);
  assert.deepEqual(
    intervals.map((i) => i.peakCount),
    [0, 0, 1, 0, 0, 0],
  );
  assert.equal(viewersAt(trend, 0), 0);
  assert.equal(viewersAt(trend, 121_000), 0);
  assert.equal(viewersAt([], 0), null);
  const missing = reportTrend(
    {
      durationMs: 10_000,
      trend: [],
      peak: null,
      timeline: [change(0, "코트"), order(7_000)],
    },
    5,
  );
  assert.deepEqual(missing.intervals, [
    {
      startMs: 0,
      endMs: 10_000,
      peakCount: null,
      orderCount: 1,
      introductions: [{ offsetMs: 0, productName: "코트" }],
    },
  ]);
});

test("T-300-2 첫 100줄 뒤의 묶음 주문과 종료 시각 주문도 정확히 한 번 센다", () => {
  const timeline: ReportEntry[] = [
    ...Array<ReportEntry>(100).fill({ type: "ENTERED", offsetMs: 0 }),
    ...[0, 59_999, 60_000, 299_999, 300_000, 600_000, 600_001, 900_000].map(
      order,
    ),
  ];
  const report = { ...source, durationMs: 600_000, timeline };
  const one = reportTrend(report, 1);
  assert.deepEqual(
    one.intervals.map((i) => i.orderCount),
    [2, 1, 0, 0, 1, 1, 0, 0, 0, 1],
  );
  const five = reportTrend(report, 5);
  assert.deepEqual(
    five.intervals.map((i) => i.orderCount),
    [4, 2],
  );
  for (const { intervals, afterEndOrders } of [one, five]) {
    assert.equal(afterEndOrders, 2);
    assert.equal(
      intervals.reduce((n, i) => n + i.orderCount, 0) + afterEndOrders,
      8,
    );
  }
});

test("T-300-2 반복 소개는 모두 남기고 설명 종료는 마커에서 뺀다", () => {
  const timeline = [
    change(0, "코트"),
    change(10_000, null),
    change(20_000, "코트"),
    change(60_000, "니트"),
    change(300_000, "바지"),
  ];
  const one = reportTrend({ ...source, timeline }, 1);
  assert.deepEqual(one.intervals[0].introductions, [
    { offsetMs: 0, productName: "코트" },
    { offsetMs: 20_000, productName: "코트" },
  ]);
  const five = reportTrend({ ...source, timeline }, 5);
  assert.equal(five.intervals[0].introductions.length, 3);
  assert.equal(five.intervals[1].introductions[0].productName, "바지");
  assert.equal(five.afterEndOrders, 0);
});

test("T-300-2 한 구간보다 짧은 방송도 종료 시각까지만 그린다", () => {
  const report = {
    durationMs: 20_000,
    peak: { offsetMs: 0, count: 2 },
    trend: [
      { offsetMs: 0, count: 2 },
      { offsetMs: 20_000, count: 0 },
    ],
    timeline: [order(20_000), order(20_001)],
  };
  const short = reportTrend(report, 5);
  assert.deepEqual(short.intervals, [
    {
      startMs: 0,
      endMs: 20_000,
      peakCount: 2,
      orderCount: 1,
      introductions: [],
    },
  ]);
  assert.equal(short.afterEndOrders, 1);
  const empty = reportTrend(
    { durationMs: 0, peak: null, trend: [], timeline: [order(1)] },
    1,
  );
  assert.deepEqual(empty.intervals, []);
  assert.equal(empty.afterEndOrders, 1);
});

test("T-300-4 같은 초에 시작하고 끝나는 구간만 밀리초까지 표시한다", () => {
  assert.equal(elapsedRange(0, 221), "0:00.000 ~ 0:00.221");
  assert.equal(elapsedRange(60_000, 60_001), "1:00.000 ~ 1:00.001");
  assert.equal(elapsedRange(300_000, 300_999), "5:00.000 ~ 5:00.999");
  assert.equal(elapsedRange(3_600_000, 3_600_015), "1:00:00.000 ~ 1:00:00.015");
  assert.equal(elapsedRange(0, 60_000), "0:00 ~ 1:00");
  assert.equal(elapsedRange(60_000, 61_000), "1:00 ~ 1:01");
  assert.equal(elapsedRange(3_600_000, 3_602_500), "1:00:00 ~ 1:00:02");
});

test("T-300-4 짧은 마지막 구간의 막대를 고르면 그 구간의 주문이 나온다", () => {
  const boundary = 3_600_000;
  for (const minutes of [1, 5] as const) {
    for (const durationMs of [boundary + 1, boundary + 2500]) {
      const { intervals, intervalAt } = reportTrend(
        {
          ...source,
          durationMs,
          timeline: [order(boundary - 1), order(boundary)],
        },
        minutes,
      );
      for (const width of [200, 640]) {
        const { x, timeAt } = trendAxis(intervals, width);
        const start = x(boundary);
        assert.ok(((100 - start) * width) / 100 >= 8 - 1e-9);
        assert.equal(x(0), 0);
        assert.equal(x(durationMs), 100);
        assert.equal(intervalAt(timeAt((start + 100) / 200)), intervals.at(-1));
        for (const ms of [0, 59_999, boundary - 1, boundary, durationMs]) {
          assert.equal(timeAt(x(ms) / 100), ms);
        }
      }
    }
  }
});

test("T-300-4 폭이 충분하거나 마지막 구간에 주문이 없으면 원래 시간축을 쓴다", () => {
  for (const [durationMs, timeline, width] of [
    [60_001, [order(0), order(60_002)], 200],
    [120_000, [order(120_000)], 200],
    [70_000, [order(70_000)], 640],
    [60_001, [order(60_000)], 0],
  ] as const) {
    const { intervals } = reportTrend(
      { ...source, durationMs, timeline: [...timeline] },
      1,
    );
    const { x, timeAt } = trendAxis(intervals, width);
    assert.equal(x(durationMs / 2), 50);
    assert.equal(timeAt(0.5), Math.round(durationMs / 2));
  }
});

test("T-258-3 두 시간의 짧은 최고점과 선택 시각의 실제 인원은 화면 폭과 무관하다", () => {
  const durationMs = 7_200_000;
  const trend = Array.from({ length: 7200 }, (_, i) => [
    { offsetMs: (i + 1) * 1000 - 1, count: i === 59 ? 40 : 1 },
    { offsetMs: (i + 1) * 1000, count: 0 },
  ]).flat();
  const peak = { offsetMs: 59_999, count: 40 };
  for (const minutes of [1, 5] as const) {
    const { intervals, intervalAt } = reportTrend(
      { durationMs, trend, peak, timeline: [order(durationMs)] },
      minutes,
    );
    assert.equal(intervals.length, 120 / minutes);
    assert.equal(intervals[0].peakCount, 40);
    assert.ok(intervals.slice(1).every((i) => i.peakCount === 1));
    assert.equal(intervalAt(durationMs).orderCount, 1);
    for (const width of [200, 640]) {
      const { x, timeAt } = trendAxis(intervals, width);
      for (const [ms, count] of [
        [59_998, 0],
        [59_999, 40],
        [60_000, 0],
        [durationMs - 1, 1],
        [durationMs, 0],
      ]) {
        const selected = timeAt(x(ms) / 100);
        assert.equal(selected, ms);
        assert.equal(viewersAt(trend, selected), count);
      }
    }
  }
});
