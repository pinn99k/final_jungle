import assert from "node:assert/strict";
import { test } from "node:test";
import { changeFrom, movedMeanwhile, NO_CHANGE, rebase } from "./changes.ts";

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
  assert.deepEqual(changeFrom(PADDING, { price: "85000", stocks: {} }), {
    price: { from: 90_000, to: 85_000 },
    stocks: [],
  });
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

test("T-380-11 거절된 뒤에는 그사이 팔린 만큼 적은 재고도 옮긴다", () => {
  const sold = {
    ...PADDING,
    options: [
      { id: 12, color: "검은색", size: "M", stock: 7 },
      { id: 13, color: "검은색", size: "L", stock: 2 },
    ],
  };
  const moved = (stocks: Record<number, string>) =>
    rebase({ price: "85000", stocks }, PADDING, sold);
  assert.deepEqual(moved({ 12: "15" }), {
    price: "85000",
    stocks: { 12: "12" },
  });
  // 줄인 것보다 많이 팔렸으면 0개, 0으로 적은 것은 늘 0개다.
  assert.deepEqual(moved({ 12: "2", 13: "0" }).stocks, { 12: "0", 13: "0" });
  // 거꾸로 취소돼서 늘었어도 적을 수 있는 10만 개를 넘지 않는다.
  assert.deepEqual(rebase({ stocks: { 12: "99998" } }, sold, PADDING).stocks, {
    12: "100000",
  });
  // 품절이던 칸에 0을 되돌려 적었으면 그사이 들어온 재고를 없애지 않는다. 있던 것을 0으로 적었으면 그사이 늘었어도 0개다.
  const soldOut = {
    ...PADDING,
    options: [{ ...PADDING.options[0], stock: 0 }, sold.options[1]],
  };
  assert.deepEqual(
    rebase({ stocks: { 12: "0", 13: "0" } }, soldOut, PADDING).stocks,
    { 13: "0" },
  );
  // 가격도 보이던 값으로 되돌려 적었으면 그사이 바뀐 가격을 되돌리지 않는다.
  assert.equal(
    rebase({ price: "90000", stocks: {} }, PADDING, sold).price,
    undefined,
  );
  // 지우고 아직 적지 않은 칸은 지금 재고로 돌아간다.
  assert.deepEqual(moved({ 13: "" }).stocks, {});
});
