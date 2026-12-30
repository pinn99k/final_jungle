import assert from "node:assert/strict";
import test from "node:test";
import { readInSameSession } from "./sameSession.ts";

const changed = () => new Error("바뀜");

test("T-341-6 세션이 그대로면 안 읽은 수를 돌려준다", async () => {
  const count = await readInSameSession(
    "a1",
    () => "a1",
    async () => 2,
    changed,
  );
  assert.equal(count, 2);
});

test("T-341-6 계정이 바뀌었거나 로그아웃했으면 묻지 않고 막는다", async () => {
  let asked = 0;
  const read = async () => {
    asked += 1;
    return 7;
  };
  for (const now of ["b1", undefined]) {
    await assert.rejects(
      readInSameSession("a1", () => now, read, changed),
      /바뀜/,
    );
  }
  assert.equal(asked, 0);
});

test("T-341-6 묻는 사이에 계정이 바뀌면, 돌아왔더라도 늦게 온 답을 버린다", async () => {
  // A에서 B로 바뀐 채 끝나는 경우와, 다시 A로 로그인한 경우(토큰은 새것이다).
  for (const later of ["b1", "a2"]) {
    let now = "a1";
    let answer!: (count: number) => void;
    const reading = readInSameSession(
      "a1",
      () => now,
      () => new Promise<number>((resolve) => (answer = resolve)),
      changed,
    );
    now = later;
    answer(7);
    await assert.rejects(reading, /바뀜/);
  }
});
