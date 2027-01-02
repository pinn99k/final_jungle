import { test } from "node:test";
import assert from "node:assert/strict";
import { clearSoldOut } from "./clearSoldOut.ts";

test("T-448-1 품절 확인 후 다시 들어왔거나 수량을 바꾼 상품은 남긴다", async () => {
  const rows = [0, 0, 0, 1, 0].map((stock, optionId) => ({
    stock,
    optionId,
    quantity: 1,
  }));
  const calls: number[] = [];
  const updated = rows.map((r) => ({ ...r }));
  updated[2].quantity = 2;
  const result = await clearSoldOut(rows, { items: updated }, async (id) => {
    calls.push(id);
    updated[1].stock = 3;
    return { items: updated.filter((row) => !calls.includes(row.optionId)) };
  });
  assert.deepEqual(calls, [0, 4]);
  assert.equal(result.count, 2);
  await assert.rejects(
    clearSoldOut(rows, { items: rows }, async () => {
      throw Error("연결 실패");
    }),
    /연결 실패/,
  );
});
