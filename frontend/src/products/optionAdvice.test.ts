import { test } from "node:test";
import assert from "node:assert/strict";
import { availableInstead, pickedAtFirst } from "./optionChoice.ts";
test("T-447-1 품절된 조합과 같은 크기로 살 수 있는 색만 안내한다", () => {
  const options = [
    { id: 1, color: "검정", size: "M", stock: 0 },
    { id: 2, color: "남색", size: "M", stock: 2 },
    { id: 3, color: "아이보리", size: "L", stock: 2 },
  ];
  const pick = pickedAtFirst(options);
  assert.deepEqual(availableInstead(options, pick), [
    { color: "검정", size: "M", colors: ["남색"] },
  ]);
  assert.deepEqual(pick, { color: null, size: null });
  assert.deepEqual(availableInstead(options, { color: "남색", size: "M" }), []);
});
