import assert from "node:assert/strict";
import { test } from "node:test";
import { mustRead, soundRule } from "./soundRule.ts";

const quiet = {
  caught: false,
  speechOff: false,
  askedAt: 100,
  readAt: 101,
  gaveUpAt: 0,
  hears: true,
  heardElsewhere: false,
  lost: false,
  videoLost: false,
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
  const unread = { ...quiet, readAt: 0 };
  assert.equal(soundRule(quiet).soundOff, false);
  assert.equal(soundRule(unread).soundOff, true);
  assert.equal(soundRule({ ...unread, gaveUpAt: 30_100 }).soundOff, false);
  assert.equal(
    soundRule({ ...unread, gaveUpAt: 30_100, caught: true }).soundOff,
    false,
    "다시 잇기 전에 알던 걸린 말",
  );
  assert.equal(
    soundRule({ ...unread, gaveUpAt: 30_100, readAt: 40_000, caught: true })
      .soundOff,
    true,
    "뒤늦게 확인한 걸린 말",
  );
});

test("T-225-11 다시 이으면 그 전에 읽은 것은 믿지 않고, 이을 때마다 다시 알아낸다", () => {
  let now = { ...quiet };
  assert.equal(soundRule(now).soundOff, false, "처음 읽어 걸린 말이 없다");
  // 끊긴 사이에 말이 걸렸고 그 소식은 놓쳤다. 이은 뒤의 읽기는 실패해 readAt이 그대로다.
  now = { ...now, askedAt: 5_000 };
  assert.equal(soundRule(now).soundOff, true, "다시 읽기 전");
  assert.equal(mustRead(now.askedAt, now.readAt), true, "계속 다시 묻는다");
  // 다른 소식 없이 읽기가 돌아왔다.
  now = { ...now, readAt: 9_000, caught: true };
  assert.deepEqual(soundRule(now), {
    caught: true,
    unread: false,
    soundOff: true,
    unsure: false,
  });
  assert.equal(mustRead(now.askedAt, now.readAt), false);

  // 한 번 포기했어도 다음에 이을 때는 처음부터다.
  const gaveUp = { ...quiet, askedAt: 5_000, gaveUpAt: 35_000 };
  assert.equal(soundRule(gaveUp).soundOff, false);
  assert.equal(soundRule({ ...gaveUp, askedAt: 60_000 }).soundOff, true);
});

test("T-225-11 영상이 끊긴 동안 꺼 두어, 이어지는 순간의 소리가 새지 않는다", () => {
  const lost = { ...quiet, videoLost: true };
  assert.equal(soundRule(lost).soundOff, true);
  assert.equal(soundRule(lost).unread, false, "알아내지 못한 것은 아니다");
  assert.equal(soundRule({ ...lost, speechOff: true }).soundOff, false);
});

test("T-225-12 말을 듣지 않는 서버이면 걸린 말을 읽지 못해도 소리를 끄지 않는다", () => {
  const unread = { ...quiet, readAt: 0, hears: false };
  const off = soundRule({ ...unread, speechOff: true });
  assert.equal(off.soundOff, false);
  assert.equal(off.unread, false, "30초 뒤에 켰다고 알릴 것도 없다");
  assert.equal(soundRule(unread).soundOff, true, "듣는 서버이거나 아직 모른다");
  assert.equal(
    soundRule({ ...quiet, speechOff: true, caught: true }).soundOff,
    true,
    "듣던 때에 걸린 말이 남아 있다",
  );
});
