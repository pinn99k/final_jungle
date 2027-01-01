import assert from "node:assert/strict";
import { test } from "node:test";
import { MOST_MORE, readMore, searchPath, withMore } from "./searchPath.ts";

test("T-353-11 더한 말을 적은 차례대로 읽고, 빈 말과 되풀이한 말은 버린다", () => {
  const params = new URLSearchParams(
    "q=패딩&more=10만원, 흰색&more= &more=방수 &more=방수",
  );
  assert.deepEqual(readMore(params), ["10만원, 흰색", "방수"]);
});

test("T-353-11 서버가 받는 수와 길이까지만 읽는다", () => {
  const params = new URLSearchParams();
  "가나다라마바".split("").forEach((word) => params.append("more", word));
  assert.equal(readMore(params).length, MOST_MORE);
  assert.equal(
    readMore(new URLSearchParams({ more: "가".repeat(200) }))[0].length,
    100,
  );
});

test("T-353-11 말을 더하거나 지워도 순서와 가격과 보던 칸이 남는다", () => {
  const params = new URLSearchParams(
    `${searchPath("패딩").slice(2)}&more=방수&sort=PRICE_LOW&tab=products`,
  );
  const next = withMore(params, ["방수", "흰색"]);
  assert.deepEqual(readMore(next), ["방수", "흰색"]);
  assert.equal(next.get("q"), "패딩");
  assert.equal(next.get("sort"), "PRICE_LOW");
  assert.equal(next.get("tab"), "products");
  assert.deepEqual(readMore(withMore(next, [])), []);
});
