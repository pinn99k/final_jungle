import { test } from "node:test";
import assert from "node:assert/strict";
import { mention, mentioned } from "./chatMention.ts";
test("T-446-1 작성을 유지하고 내 이름과 긴 다른 이름을 구분한다", () => {
  assert.equal(mention("살구", "안녕"), "@살구 안녕");
  assert.equal(mention("살구", "@살구 안녕"), "@살구 안녕");
  assert.equal(mention("살구", "가".repeat(197)), null);
  assert.equal(mentioned("맞아요 @살구!", "살구"), true);
  assert.equal(mentioned("@살구나무", "살구"), false);
});
