import assert from "node:assert/strict";
import { test } from "node:test";
import { rest, sentences } from "./hostVoice.ts";

test("T-315-5 자막은 문장마다 글자 수만큼 자리를 나눈다", () => {
  assert.deepEqual(sentences("모자는 없어요. 대신 깃이 높아요!"), [
    { text: "모자는 없어요.", from: 0 },
    { text: "대신 깃이 높아요!", from: 8 / 18 },
  ]);
});

test("T-315-5 가격의 쉼표와 소수점에서는 나누지 않는다", () => {
  assert.equal(sentences("129,000원이고 1.2kg이에요.").length, 1);
});

test("T-315-6 도중에 소리를 켜면 남은 말만 읽는다", () => {
  const text = "모자는 없어요. 대신 깃이 높아요!";
  assert.equal(rest(text, 0), text);
  assert.equal(rest(text, 0.4), "대신 깃이 높아요!");
  assert.equal(rest(text, 1), "");
});
