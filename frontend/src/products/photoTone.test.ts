import assert from "node:assert/strict";
import { test } from "node:test";
import { defaultTone, photoTone } from "./photoTone.ts";

test("대표 사진의 따뜻한 색과 차가운 색을 구분한다", () => {
  const examples = [
    [[235, 40, 50], "berry"],
    [[254, 135, 40], "apricot"],
    [[250, 218, 63], "honey"],
    [[60, 165, 98], "mint"],
    [[58, 126, 219], "sky"],
    [[163, 97, 244], "iris"],
  ] as const;
  for (const [rgb, tone] of examples) {
    assert.equal(photoTone(new Uint8ClampedArray([...rgb, 255])), tone);
  }
});

test("사진의 흰 바탕과 투명한 점이 상품의 색을 덮지 않는다", () => {
  const pixels = new Uint8ClampedArray(400 * 4).fill(255);
  for (let i = 0; i < 50; i++) pixels.set([230, 40, 80, 255], i * 4);
  for (let i = 50; i < 200; i++) pixels.set([0, 190, 0, 0], i * 4);
  assert.equal(photoTone(pixels), "berry");
});

test("무채색과 빈 사진은 대비가 다른 기본색으로 나뉜다", () => {
  assert.equal(photoTone(new Uint8ClampedArray([45, 45, 45, 255])), "iris");
  assert.equal(photoTone(new Uint8ClampedArray([249, 248, 250, 255])), "sky");
  assert.equal(photoTone(new Uint8ClampedArray([255, 45, 55, 0])), "apricot");
  assert.equal(photoTone(new Uint8ClampedArray(0)), "apricot");
});

test("주소의 질의나 해시가 바뀌어도 같은 사진에는 같은 색을 고른다", () => {
  assert.equal(
    defaultTone("product.jpg"),
    defaultTone("https://example.test/uploads/product.jpg?size=1600#hero"),
  );
  assert.equal(defaultTone(), "apricot");
});
