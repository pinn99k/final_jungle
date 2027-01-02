import { test } from "node:test";
import assert from "node:assert/strict";
import { unreadAfter, chatTime } from "./chatReading.ts";
test("T-445-1 도착한 글만 세고 맨 아래로 이동하면 경계가 사라진다", () => {
  const rows = [{ id: 1 }, { id: 4 }, { id: 12 }];
  assert.deepEqual(unreadAfter(rows, 1), { count: 2, first: 4 });
  assert.equal(unreadAfter(rows).count, 0);
  assert.equal(unreadAfter(rows, 12).count, 0);
});

test("T-374-9 지난 채팅을 읽는 중 판매자 답변만 와도 읽지 않은 첫 글로 표시한다", () => {
  const rows = [{ id: 4 }, { id: 4, arrival: 1 }, { id: 2, arrival: 2 }];
  assert.deepEqual(unreadAfter(rows, 4, 1), { count: 1, first: "answer-2" });
  assert.equal(unreadAfter(rows, 4, 2).count, 0);
  assert.deepEqual(unreadAfter(rows, 0, 0), { count: 3, first: 4 });
});

test("T-445-1 글을 보낸 시각은 방송이 시작된 지 얼마나 됐든 한국 시각으로 표시한다", () => {
  const start = "2026-12-31T06:55:00.000Z";
  assert.equal(chatTime(start, 0), "15:55");
  assert.equal(chatTime(start, 971000), "16:11");
  assert.equal(chatTime(start, 3599999), "16:54");
  assert.equal(chatTime(start, 3600000), "16:55");
  assert.equal(chatTime(start, 7200000), "17:55");
});

test("T-445-1 한국 자정과 한 자리 시·분에 0을 붙이고 알 수 없는 시각은 생략한다", () => {
  const start = "2027-01-01T23:59:59.500+09:00";
  assert.equal(chatTime(start, 499), "23:59");
  assert.equal(chatTime(start, 500), "00:00");
  assert.equal(chatTime(start, 32700500), "09:05");
  assert.equal(chatTime(null, 0), undefined);
  assert.equal(chatTime("invalid", 0), undefined);
  assert.equal(chatTime(start, NaN), undefined);
});
