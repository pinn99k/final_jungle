import assert from "node:assert/strict";
import test from "node:test";
import { latestStock } from "./stocks.ts";

const option = { id: 1, color: "검정", size: "M", stock: 3 };

test("T-205-2 조회 도중 품절되거나 같은 수량이 두 번 와도 소식이 우선한다", () => {
  const update = { stock: 0, at: 12 };
  const sold = latestStock(option, update, 10);
  assert.deepEqual(sold, { ...option, stock: 0 });
  assert.deepEqual(latestStock(sold, update, 10), sold);
  assert.equal(option.stock, 3);
});

test("T-205-2 재연결보다 오래된 소식과 바뀌지 않은 옵션은 조회한 수량을 쓴다", () => {
  assert.equal(latestStock(option, { stock: 4, at: 8 }, 10), option);
  assert.equal(latestStock(option, undefined, 10), option);
});
