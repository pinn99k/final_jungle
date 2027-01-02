import assert from "node:assert/strict";
import { test } from "node:test";
import { earliestStart, leadText } from "./startTime.ts";

test("T-322-33 날짜가 바뀌어도 24시간이 지나야 고를 수 있다", () => {
  const lateNight = Date.parse("2026-12-30T23:59:30+09:00");

  assert.equal(earliestStart(lateNight, 1440), "2026-12-31T23:59");
  assert.equal(earliestStart(lateNight + 60_000, 1440), "2027-01-01T00:00");
  assert.equal(earliestStart(lateNight, 5), "2026-12-31T00:04");
});

test("두어야 하는 시간을 사람의 말로 적는다", () => {
  assert.equal(leadText(1440), "24시간");
  assert.equal(leadText(90), "90분");
});
