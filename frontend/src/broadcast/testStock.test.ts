import assert from "node:assert/strict";
import { test } from "node:test";
import { empty, putBack, take, thin } from "./testStock.ts";

const option = (id: number, size: string | null, stock: number) => ({
  id,
  size,
  stock,
});

test("T-315-29 시험으로 줄인 재고는 그사이 팔린 것을 빼고 되돌린다", () => {
  const before = [option(1, "M", 30), option(2, "M", 10), option(3, "L", 5)];
  const first = thin(before);
  assert.deepEqual(first, [
    { optionId: 1, from: 30, to: 4 },
    { optionId: 2, from: 10, to: 0 },
  ]);
  const later = [option(1, "M", 3), option(2, "M", 0), option(3, "L", 5)];
  const second = empty(later);
  assert.deepEqual(second, [
    { optionId: 1, from: 3, to: 0 },
    { optionId: 3, from: 5, to: 0 },
  ]);
  const gone = [option(1, "M", 0), option(2, "M", 0), option(3, "L", 0)];
  assert.deepEqual(
    putBack(gone, take(take({}, first), second)).map(({ to }) => to),
    [29, 10, 5],
    "하나가 팔렸다",
  );
});

test("T-315-29 이미 적게 남은 것은 줄이지 않는다", () => {
  assert.deepEqual(thin([option(1, null, 1)]), []);
  assert.deepEqual(thin([option(1, null, 0)]), []);
  assert.deepEqual(thin([option(1, null, 4)]), [
    { optionId: 1, from: 4, to: 1 },
  ]);
  assert.deepEqual(thin([option(1, null, 10)]), [
    { optionId: 1, from: 10, to: 2 },
  ]);
});
