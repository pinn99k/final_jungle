import assert from "node:assert/strict";
import { test } from "node:test";
import {
  additionalFeatures,
  descriptionParts,
  productName,
} from "./productCopy.ts";

test("구분된 판매자 이름만 상품명 앞에서 덜어 낸다", () => {
  assert.equal(productName("살구 햇살구 1kg", "살구"), "햇살구 1kg");
  assert.equal(productName("살구잼", "살구"), "살구잼");
  assert.equal(productName("살구 ", "살구"), "살구 ");
  assert.equal(productName("잘 익은 살구"), "잘 익은 살구");
});

test("짧은 첫 문단은 별도로 보이고 본문 순서를 지킨다", () => {
  assert.deepEqual(
    descriptionParts(
      "  부드러운 린넨입니다.\r\n\r\n■ 특징\r\n- 통기성\r\n\r\n■ 관리  ",
    ),
    {
      intro: "부드러운 린넨입니다.",
      body: "■ 특징\r\n- 통기성\n\n■ 관리",
    },
  );
  assert.deepEqual(descriptionParts(null), { intro: "", body: "" });
  assert.deepEqual(descriptionParts("상품 설명"), {
    intro: "상품 설명",
    body: "",
  });
});

test("목록이나 소제목, 여러 줄과 긴 문장을 본문에 둔다", () => {
  for (const body of [
    "■ 소재\n면",
    "- 면 100%",
    "첫째 줄\n둘째 줄",
    "봄".repeat(151),
  ])
    assert.deepEqual(descriptionParts(body), { intro: "", body });
});

test("상품 사양은 이름과 값이 모두 같은 줄만 한 번 보여 준다", () => {
  const product = { material: "면", care: null, sizeGuide: "M" };
  const size = { label: "판매 크기", value: "M" };
  const blend = { label: "소재", value: "면 80%, 마 20%" };
  const origin = { label: "원산지", value: "한국" };
  const made = { label: "가공 국가", value: "한국" };
  assert.deepEqual(
    additionalFeatures(
      product,
      [
        { label: "소재", value: "면" },
        size,
        { label: "사이즈표", value: "M" },
        blend,
        origin,
        made,
      ],
      origin,
    ),
    [size, blend, made],
  );
});
