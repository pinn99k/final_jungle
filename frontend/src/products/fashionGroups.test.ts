import assert from "node:assert/strict";
import { test } from "node:test";
import { fashionGroups } from "./fashionGroups.ts";

test("T-97 패션은 상품이 있는 종류만 묶고 새 종류도 원래 번호로 고를 수 있다", () => {
  const kinds = ["가디건", "새 종류", "니트", "레깅스", "셔츠"].map(
    (name, id) => ({
      id,
      name,
      domain: "의류",
      category: "패션",
    }),
  );
  assert.deepEqual(fashionGroups(kinds), [
    { title: "상의", items: [kinds[4], kinds[2]] },
    { title: "하의", items: [kinds[3]] },
    { title: "아우터", items: [kinds[0]] },
    { title: "기타 패션", items: [kinds[1]] },
  ]);
  assert.deepEqual(fashionGroups([]), []);
});

test("T-97 분야가 다르고 이름이 같은 패션 종류도 각각 고를 수 있다", () => {
  const kinds = ["의류", "가방·잡화"].map((domain, id) => ({
    id,
    name: "장갑",
    domain,
    category: "패션",
  }));
  assert.deepEqual(fashionGroups(kinds), [{ title: "패션잡화", items: kinds }]);
});
