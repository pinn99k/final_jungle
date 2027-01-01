import { test } from "node:test";
import assert from "node:assert/strict";
import { mention, mentionParts } from "./chatMention.ts";
test("T-446-1 작성을 유지하고 내 이름과 긴 다른 이름을 구분한다", () => {
  assert.equal(mention("살구", "안녕"), "@살구 안녕");
  assert.equal(mention("살구", "@살구 안녕"), "@살구 안녕");
  assert.equal(mention("살구", "가".repeat(197)), null);
  assert.deepEqual(mentionParts("맞아요 @살구!", "살구"), [
    "맞아요 ",
    "@살구",
    "!",
  ]);
  for (const name of ["노란 살구", "노란 살구."]) {
    const reply = mention(name, "안녕")!;
    assert.deepEqual(mentionParts(reply, name), ["", "@" + name, " 안녕"]);
  }
  for (const text of ["@노란 살구나무", "@노란 살구.", "abc@노란 살구"]) {
    assert.deepEqual(mentionParts(text, "노란 살구"), [text]);
  }
});
