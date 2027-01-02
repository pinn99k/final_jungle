import assert from "node:assert/strict";
import { test } from "node:test";
import { facing } from "./facing.ts";

test("T-318-11 옆모습과 뒷모습을 말하는 문장에서만 상품을 돌린다", () => {
  assert.equal(facing("옆모습도 한번 보여 드릴게요."), "측면");
  assert.equal(facing("옆에서 보면 선이 더 예뻐요."), "측면");
  assert.equal(facing("뒷모습은 이렇게 떨어져요."), "후면");
  assert.equal(facing("뒷면에는 주머니가 없어요."), "후면");
  // 방향이 아닌 옆과 뒤
  for (const text of [
    "조금 뒤에 할인이 끝나요.",
    "제 옆에 두 벌이 있어요.",
    "뒤에 오신 분도 반가워요.",
    "39,000원이에요.",
    "",
  ])
    assert.equal(facing(text), "정면", text);
});
