import assert from "node:assert/strict";
import { test } from "node:test";
import { wonInWords } from "./format.ts";

test("T-380-9 가격을 말로 읽어 0을 하나 빠뜨린 것이 눈에 띈다", () => {
  assert.equal(wonInWords(90_000), "9만 원");
  assert.equal(wonInWords(9_000), "9천 원");
  assert.equal(wonInWords(900_000), "90만 원");
  assert.equal(wonInWords(85_000), "8만 5천 원");
  assert.equal(wonInWords(12_900), "1만 2,900원");
  assert.equal(wonInWords(100_500), "10만 500원");
  assert.equal(wonInWords(500), "500원");
  assert.equal(wonInWords(1), "1원");
  assert.equal(wonInWords(10_000_000), "1,000만 원");
});
