import { test } from "node:test";
import assert from "node:assert/strict";
import { unreadAfter, sinceChat } from "./chatReading.ts";
test("T-445-1 도착한 글만 세고 맨 아래로 이동하면 경계가 사라진다", () => {
  const rows = [{ id: 1 }, { id: 4 }, { id: 12 }];
  assert.deepEqual(unreadAfter(rows, 1), { count: 2, first: 4 });
  assert.equal(unreadAfter(rows).count, 0);
  assert.equal(unreadAfter(rows, 12).count, 0);
  const start = new Date(0).toISOString();
  assert.equal(sinceChat(92000, start, 40000), "방금");
  assert.equal(sinceChat(92000, start, 20000), "1분 전");
  assert.equal(sinceChat(4100000, start, 0), "1시간 전");
});

test("T-445-1 새 글이 시계보다 앞서도 방송 경과 시간과 상대 시간을 섞지 않는다", () => {
  const start = new Date(0).toISOString();
  assert.equal(sinceChat(960000, start, 971000), "방금");
  assert.equal(sinceChat(971000, start, 971000), "방금");
  assert.equal(sinceChat(971000 + 59999, start, 971000), "방금");
  assert.equal(sinceChat(971000 + 60000, start, 971000), "1분 전");
  assert.equal(sinceChat(3599999, start, 0), "59분 전");
  assert.equal(sinceChat(3600000, start, 0), "1시간 전");
  assert.equal(sinceChat(7200000, start, 0), "2시간 전");
  assert.equal(sinceChat(1, null, 0), undefined);
});
