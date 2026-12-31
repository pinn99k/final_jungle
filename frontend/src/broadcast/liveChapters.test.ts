import assert from "node:assert/strict";
import test from "node:test";
import { liveChapters } from "./liveChapters.ts";

test("T-373-4 같은 주제를 다시 말하면 시각을 모으고 다른 상품의 설명은 분리한다", () => {
  const chapters = liveChapters([
    { productId: 2, topic: "소재", offsetMs: 300000 },
    { productId: 2, topic: "사이즈", offsetMs: 132000 },
    { productId: 1, topic: "소재", offsetMs: 121000 },
    { productId: 2, topic: "소재", offsetMs: 128000 },
    { productId: 2, topic: "소재", offsetMs: 128000 },
  ]);
  assert.deepEqual(chapters.get(2)?.get("소재"), [128000, 300000]);
  assert.deepEqual(chapters.get(1)?.get("소재"), [121000]);
  assert.deepEqual(chapters.get(2)?.get("사이즈"), [132000]);
});
