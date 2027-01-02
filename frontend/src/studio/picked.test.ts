import assert from "node:assert/strict";
import { test } from "node:test";
import { pickedFrom, withProducts } from "./picked.ts";

test("앞 화면에서 고른 내 상품이 순서대로 담긴다", () => {
  const url = new URL(withProducts("/studio/ai/new", [7, 3]), "http://a");
  assert.equal(url.pathname, "/studio/ai/new");
  assert.deepEqual(
    pickedFrom(url.searchParams, [{ id: 3 }, { id: 7 }, { id: 9 }]),
    [7, 3],
  );
});

test("남의 상품, 겹친 번호, 번호가 아닌 것은 담지 않는다", () => {
  const params = new URLSearchParams(
    "product=3&product=3&product=99&product=x",
  );
  assert.deepEqual(pickedFrom(params, [{ id: 3 }]), [3]);
  assert.deepEqual(pickedFrom(new URLSearchParams(), [{ id: 3 }]), []);
});
