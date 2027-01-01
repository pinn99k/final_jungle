import assert from "node:assert/strict";
import { test } from "node:test";
import {
  carried,
  FOUND_SORTS,
  rangeName,
  readChoices,
  readPrice,
  withChoices,
} from "./listChoices.ts";

const NOTHING = { sort: undefined, minPrice: undefined, maxPrice: undefined };
const read = (query: string) => readChoices(new URLSearchParams(query));

test("T-353-5 주소에 담긴 순서와 가격을 읽고, 모르는 값은 고르지 않은 것으로 본다", () => {
  assert.deepEqual(read("sort=TRENDING&minPrice=10000&maxPrice=30000"), {
    sort: "TRENDING",
    minPrice: 10_000,
    maxPrice: 30_000,
  });
  assert.deepEqual(read(""), NOTHING);
  assert.deepEqual(read("sort=NEWEST"), NOTHING);
  assert.equal(
    readChoices(new URLSearchParams("sort=NEWEST"), FOUND_SORTS).sort,
    "NEWEST",
  );
  assert.deepEqual(read("sort=BEST"), NOTHING);
  assert.deepEqual(read("sort=싼것&minPrice=-1&maxPrice=99999999999"), NOTHING);
});

test("T-353-5 순서와 가격을 바꿔도 고른 종류가 남고, 종류를 바꾸면 순서와 가격만 이어 간다", () => {
  const params = new URLSearchParams("kind=3&sort=POPULAR&minPrice=10000");
  assert.equal(
    withChoices(params, { sort: "PRICE_LOW" }).toString(),
    "kind=3&sort=PRICE_LOW&minPrice=10000",
  );
  assert.equal(
    withChoices(params, { sort: undefined, minPrice: undefined }).toString(),
    "kind=3",
  );
  assert.equal(carried(params).toString(), "sort=POPULAR&minPrice=10000");
});

test("T-353-5 가격으로 읽을 수 없는 것은 적지 않은 것으로 본다", () => {
  assert.equal(readPrice("12000"), 12_000);
  for (const wrong of ["", "3만", "0", "-5", "1e5", "2147483648", null]) {
    assert.equal(readPrice(wrong), undefined, String(wrong));
  }
});

test("T-353-5 걸린 가격을 한 말로 적는다", () => {
  assert.equal(rangeName({ minPrice: 30_000, maxPrice: 50_000 }), "3만~5만원");
  assert.equal(
    rangeName({ minPrice: 12_000, maxPrice: 45_500 }),
    "12,000~45,500원",
  );
  assert.equal(rangeName({ minPrice: 20_000 }), "20,000원 이상");
  assert.equal(rangeName({ maxPrice: 20_000 }), "20,000원 이하");
});
