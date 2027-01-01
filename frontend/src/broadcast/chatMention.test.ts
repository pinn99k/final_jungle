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
});

test("T-446-1 공백이 있는 이름과 첫 단어가 같은 이름을 양쪽에서 구분한다", () => {
  for (const name of ["노란 살구", "노란 살구."]) {
    const reply = mention(name, "안녕")!;
    assert.deepEqual(mentionParts(reply, "노란"), [reply]);
    assert.equal(reply, `@"${name}" 안녕`);
    assert.equal(mention(name, reply), reply);
    assert.deepEqual(mentionParts(reply, name), ["", `@"${name}"`, " 안녕"]);
  }
  const short = mention("노란", "살구 안녕")!;
  assert.deepEqual(mentionParts(short, "노란"), ["", "@노란", " 살구 안녕"]);
  assert.deepEqual(mentionParts(short, "노란 살구"), [short]);
  for (const text of [
    "@노란 살구나무",
    "@노란 살구.",
    "abc@노란 살구",
    '@"노란 살구."',
    '@"노란 살구나무"',
    'abc@"노란 살구"',
  ]) {
    assert.deepEqual(mentionParts(text, "노란 살구"), [text]);
  }
  assert.equal(mention("노란 살구", "가".repeat(191))?.length, 200);
  assert.equal(mention("노란 살구", "가".repeat(192)), null);
});
