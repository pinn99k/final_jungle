import assert from "node:assert/strict";
import { test } from "node:test";
import { byDay } from "./days.ts";

test("T-454-1 알림은 한국 날짜가 바뀔 때만 나누고 원래 순서와 읽음 상태를 보존한다", () => {
  const rows = [
    "2026-12-31T15:00:00Z",
    "2026-12-31T14:59:59Z",
    "2026-12-30T15:00:00Z",
    "2026-12-30T14:59:59Z",
  ].map((createdAt, id) => ({
    createdAt,
    id,
    kind: "TEST",
    targetId: 3,
    message: "알림",
    read: id > 1,
  }));
  const groups = byDay(rows, Date.parse("2026-12-31T15:00:01Z"));
  assert.deepEqual(
    groups.map((day) => [day.date, day.label, day.items.length]),
    [
      ["2027-01-01", "오늘", 1],
      ["2026-12-31", "어제", 2],
      ["2026-12-30", undefined, 1],
    ],
  );
  assert.deepEqual(
    groups.flatMap((day) => day.items),
    rows,
  );
});
