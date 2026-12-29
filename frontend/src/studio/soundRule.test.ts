import assert from "node:assert/strict";
import { test } from "node:test";
import { soundRule } from "./soundRule.ts";

const quiet = {
  caught: false,
  read: true,
  gaveUp: false,
  hears: true,
  heardElsewhere: false,
  lost: false,
};

test("T-225-10 걸린 말이 남았는데 어느 창도 듣지 않으면 들을 수 없는 것이다", () => {
  const caught = { ...quiet, caught: true };
  assert.equal(soundRule(caught).unsure, false);
  assert.equal(soundRule({ ...caught, hears: false }).unsure, true);
  assert.equal(
    soundRule({ ...caught, hears: false, heardElsewhere: true }).unsure,
    false,
  );
  assert.equal(soundRule({ ...caught, lost: true }).unsure, true);
  assert.equal(
    soundRule({ ...quiet, hears: false }).unsure,
    false,
    "꺼지지 않았으면 켤 것도 없다",
  );
});

test("T-225-11 걸린 말이 있는지 읽지 못했으면 소리를 내보내지 않고, 포기하면 켠다", () => {
  const unread = { ...quiet, read: false };
  assert.equal(soundRule(quiet).soundOff, false);
  assert.equal(soundRule(unread).soundOff, true);
  assert.equal(soundRule({ ...unread, gaveUp: true }).soundOff, false);
  assert.equal(
    soundRule({ ...unread, gaveUp: true, caught: true }).soundOff,
    true,
    "뒤늦게 알게 된 걸린 말",
  );
});
