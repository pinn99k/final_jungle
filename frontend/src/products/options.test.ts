import assert from "node:assert/strict";
import { test } from "node:test";
import type { ProductForm } from "../api/products.ts";
import { choose, combosOf, NO_OPTIONS, toOptions } from "./options.ts";

const PADDING = {
  color: { label: "색상", required: false },
  sizes: ["M", "L"],
} as ProductForm;

/** 화면에서 누르고 적는 순서대로 움직인다. */
function seller() {
  let draft = NO_OPTIONS;
  const toggle = (chosen: string[], value: string) =>
    chosen.includes(value)
      ? chosen.filter((each) => each !== value)
      : [...chosen, value];
  const at = (color: string | null, size: string | null) =>
    combosOf(PADDING, draft).find(
      (combo) => combo.color === color && combo.size === size,
    )!;
  return {
    color: (color: string) => {
      draft = choose(PADDING, draft, { colors: toggle(draft.colors, color) });
    },
    size: (size: string) => {
      draft = choose(PADDING, draft, {
        sizes: toggle(draft.sizes, size),
        sizesFrom: String(PADDING.sizes),
      });
    },
    write: (color: string | null, size: string | null, stock: string) => {
      const { key } = at(color, size);
      draft = { ...draft, stocks: { ...draft.stocks, [key]: stock } };
    },
    stock: (color: string | null, size: string | null) => at(color, size).stock,
    sent: () => toOptions(PADDING, draft),
  };
}

test("T-281-4 재고를 먼저 적고 색과 크기를 골라도 그대로다", () => {
  const page = seller();
  page.write(null, null, "5");
  page.color("검정");
  assert.equal(page.stock("검정", null), "5");
  page.size("M");
  assert.equal(page.stock("검정", "M"), "5");
});

test("T-281-4 색을 뺐다가 재고를 고치고 다시 고르면 고친 수다", () => {
  const page = seller();
  page.write(null, null, "5");
  page.color("검정");
  page.color("검정");
  page.write(null, null, "9");
  page.color("검정");
  assert.equal(page.stock("검정", null), "9");
});

test("T-281-4 뺀 색의 재고가 새로 고른 색에 들어가지 않는다", () => {
  const page = seller();
  page.color("검정");
  page.write("검정", null, "5");
  page.color("검정");
  page.color("빨강");
  assert.equal(page.stock("빨강", null), "");
});

test("T-281-4 뺀 크기의 재고가 새로 고른 크기에 들어가지 않는다", () => {
  const page = seller();
  page.color("검정");
  page.write("검정", null, "10");
  page.size("M");
  page.write("검정", "M", "5");
  page.size("M");
  assert.equal(page.stock("검정", null), "10");
  page.size("L");
  assert.equal(page.stock("검정", "L"), "10");
});

test("T-281-4 둘 다 뺐다가 다시 골라도 색마다 적은 수가 남는다", () => {
  const page = seller();
  page.color("검정");
  page.color("흰색");
  page.write("검정", null, "10");
  page.write("흰색", null, "20");
  page.color("검정");
  page.color("흰색");
  page.color("검정");
  assert.equal(page.stock("검정", null), "10");
  page.color("흰색");
  assert.equal(page.stock("흰색", null), "20");
});

test("T-281-4 비운 색은 뺐다가 다시 골라도 비어 있어 팔지 않고, 0은 품절로 보낸다", () => {
  const page = seller();
  page.color("검정");
  page.color("흰색");
  page.write("검정", null, "10");
  page.write("검정", null, "");
  page.write("흰색", null, "20");
  page.color("검정");
  page.color("흰색");
  page.color("검정");
  page.color("흰색");
  assert.deepEqual(page.sent(), [{ color: "흰색", size: null, stock: 20 }]);
  page.write("검정", null, "0");
  assert.deepEqual(page.sent(), [
    { color: "검정", size: null, stock: 0 },
    { color: "흰색", size: null, stock: 20 },
  ]);
});
