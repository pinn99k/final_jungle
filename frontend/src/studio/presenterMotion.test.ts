import test from "node:test";
import assert from "node:assert/strict";
import {
  presenterMotion,
  speechCursor,
  planGestures,
} from "./presenterMotion.ts";
const front = {
  direction: "정면",
  text: "안녕하세요. 지금 이 소파를 살펴보세요.",
} as const;
test("T-318-3 인사와 상품 소개, 가격 강조에 맞춰 손동작이 바뀐다", () => {
  const first = presenterMotion(front, 1, 0.16, 0.4);
  const middle = presenterMotion(front, 4, 0.72, 0.4);
  assert.equal(first.wave, 1);
  assert.equal(first.show, 0);
  assert.equal(middle.wave, 0);
  assert.equal(middle.show, 1);
  assert.equal(middle.beat, 0);
  const back = presenterMotion(
    { direction: "후면", text: "뒷모습입니다. 가격은 백만 원입니다." },
    3,
    0.6,
    0.4,
  );
  assert.equal(back.beat, 1);
  assert.equal(presenterMotion(front, 6, 1, 0).show, 0);
});
test("T-318-3 말이 끊기면 입을 닫고 같은 시각에는 같은 표정을 쓴다", () => {
  const line = { direction: "측면", text: "아이우에오" } as const;
  for (let k = 0; k < 5; k++) {
    const pose = presenterMotion(line, 1.42, (k + 0.5) / 5, 0.3);
    assert.equal(pose.vowel, k);
    assert.ok(pose.open > 0);
    assert.equal(pose.blink, 1);
  }
  assert.equal(presenterMotion(line, 2.7, 0.8, 0).open, 0);
  assert.equal(presenterMotion(line, 2.7, 0.8, 0).blink, 0);
});

test("T-318-11 같은 방향에서 대사를 고치면 손동작과 발음이 달라진다", () => {
  const pose = (text: string) =>
    presenterMotion({ ...front, text }, 1, 0.42, 0.5);
  assert.equal(pose("안녕하세요").wave, 1);
  assert.equal(pose("팔걸이를 보세요").detail, 1);
  assert.equal(pose("폭이 넓어요").wide, 1);
  assert.equal(pose("할인 중입니다").beat, 1);
  assert.equal(pose("감사합니다").bow, 1);
  assert.equal(pose("감사합니다").wave, 0);
  assert.notEqual(pose("아아아").vowel, pose("우우우").vowel);
  assert.deepEqual(
    planGestures("안녕하세요. 가격은 백만 원입니다. 감사합니다.").map(
      (c) => c.kind,
    ),
    ["wave", "beat", "bow"],
  );
});

test("T-318-3 앞뒤 무음과 중간 쉼은 다음 음절을 앞당기지 않는다", () => {
  const samples = new Float32Array(1000);
  samples.fill(0.2, 100, 300);
  samples.fill(0.2, 700, 900);
  const pos = speechCursor("아. 이", samples, 1000);
  assert.equal(pos(0.05), 0);
  assert.equal(pos(0.4), pos(0.65));
  assert.ok(pos(0.25) < 0.25);
  assert.ok(pos(0.8) > 0.75);
  assert.equal(pos(1), 1);
});
