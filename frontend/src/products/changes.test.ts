import assert from "node:assert/strict";
import { test } from "node:test";
import { changeFrom, movedMeanwhile, NO_CHANGE } from "./changes.ts";

const PADDING = {
  id: 2,
  name: "패딩",
  price: 90_000,
  priceLocked: false,
  options: [
    { id: 12, color: "검은색", size: "M", stock: 10 },
    { id: 13, color: "검은색", size: "L", stock: 3 },
  ],
};

test("T-380-11 화면에 보이던 값과 다른 것만 보낸다", () => {
  assert.equal(changeFrom(PADDING, NO_CHANGE), undefined);
  assert.equal(
    changeFrom(PADDING, { price: "90000", stocks: { 12: "10" } }),
    undefined,
  );
  assert.deepEqual(
    changeFrom(PADDING, { price: "85000", stocks: { 12: "15", 13: "3" } }),
    {
      price: { from: 90_000, to: 85_000 },
      stocks: [{ optionId: 12, from: 10, to: 15 }],
    },
  );
  assert.deepEqual(changeFrom(PADDING, { stocks: { 13: "0" } }), {
    stocks: [{ optionId: 13, from: 3, to: 0 }],
  });
});

test("T-380-11 적는 사이 방송이 시작됐으면 가격은 보내지 않는다", () => {
  const onAir = { ...PADDING, priceLocked: true };
  assert.equal(changeFrom(onAir, { price: "85000", stocks: {} }), undefined);
  assert.deepEqual(
    changeFrom(onAir, { price: "85000", stocks: { 12: "15" } }),
    {
      stocks: [{ optionId: 12, from: 10, to: 15 }],
    },
  );
});

test("T-380-11 저장하는 사이 팔려 적은 것과 다르면 알려 준다", () => {
  const change = { stocks: [{ optionId: 12, from: 10, to: 15 }] };
  assert.deepEqual(movedMeanwhile(change, PADDING), [
    { name: "검은색 / M", typed: 15, now: 10 },
  ]);
  const saved = {
    ...PADDING,
    options: [{ id: 12, color: "검은색", size: "M", stock: 15 }],
  };
  assert.deepEqual(movedMeanwhile(change, saved), []);
});
