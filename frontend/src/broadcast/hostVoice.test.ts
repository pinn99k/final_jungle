import assert from "node:assert/strict";
import { test } from "node:test";
import type { HostLine } from "../api/hostLines.ts";
import { createHostVoice, sentences } from "./hostVoice.ts";

test("T-315-8 자막은 문장마다 글자 수만큼 자리를 나누고, 가격의 쉼표와 소수점에서는 나누지 않는다", () => {
  assert.deepEqual(sentences("모자는 없어요. 대신 깃이 높아요!"), [
    { text: "모자는 없어요.", from: 0 },
    { text: "대신 깃이 높아요!", from: 8 / 18 },
  ]);
  assert.equal(sentences("129,000원이고 1.2kg이에요.").length, 1);
});

const RATE = 8_000;

/** 브라우저의 소리를 흉내 낸다. 시계는 시험이 손으로 민다. */
function fakeAudio(state = "running") {
  const nodes: { from: number; skipped: number; until: number }[] = [];
  const heard = new EventTarget();
  const context = Object.assign(heard, {
    state,
    currentTime: 0,
    baseLatency: 0,
    outputLatency: 0,
    destination: {},
    createGain: () => ({
      connect() {},
      gain: {
        value: 1,
        setValueAtTime() {},
        linearRampToValueAtTime() {},
      },
    }),
    createBufferSource: () => {
      const node = { from: 0, skipped: 0, until: Infinity };
      return {
        buffer: null as AudioBuffer | null,
        connect() {},
        start(from: number, skipped: number) {
          node.from = from;
          node.skipped = skipped;
          node.until = from + this.buffer!.duration - skipped;
          nodes.push(node);
        },
        stop: (at: number) => (node.until = at),
      };
    },
    // 받은 글자 수가 곧 소리의 길이(초)다. 앞의 반은 조용하고 뒤의 반은 크다.
    decodeAudioData: async (bytes: ArrayBuffer) => {
      const length = bytes.byteLength * RATE;
      const data = Float32Array.from({ length }, (_, i) =>
        i < length / 2 ? 0 : Math.sin(i * 0.4),
      );
      return {
        duration: bytes.byteLength,
        sampleRate: RATE,
        getChannelData: () => data,
      };
    },
    close: async () => {},
  });
  let time = 0;
  const asked: string[] = [];
  const voice = createHostVoice(
    context as unknown as AudioContext,
    async (url) => {
      asked.push(url);
      if (url === "없음") throw new Error("소리 404");
      return new ArrayBuffer(Number(url));
    },
    () => time * 1000,
  );
  return {
    voice,
    nodes,
    asked,
    context,
    /** 손님의 시계와 소리의 시계를 함께 민다. 소리가 막혀 있으면 소리의 시계는 서 있다. */
    async pass(seconds: number) {
      time += seconds;
      if (context.state === "running") context.currentTime += seconds;
      await settle();
    },
    async unlock() {
      context.state = "running";
      heard.dispatchEvent(new Event("statechange"));
      await settle();
    },
  };
}

const settle = () => new Promise((resolve) => setTimeout(resolve, 5));

/** 소리의 길이(초)를 적으면 그만큼 말하는 한마디. */
const line = (id: string, sounds: number[], startsInMs = 1_000): HostLine => ({
  id,
  text: "모자는 없어요. 대신 깃이 높아요!",
  sounds: sounds.map((ms) => ({ url: `${ms}`, ms: ms * 1000 })),
  startsInMs,
  durationMs: sounds.reduce((sum, s) => sum + s, 0) * 1000,
  faces: [
    { atMs: 0, emotion: "neutral" },
    { atMs: 3_000, emotion: "happy" },
  ],
  energy: 1,
  gesture: "idle",
  productId: null,
  replyTo: null,
});

test("T-315-9 소리, 입, 표정, 자막이 소리의 시계 하나로 움직인다", async () => {
  const { voice, nodes, pass } = fakeAudio();
  voice.say(line("1", [4]));
  await settle();
  assert.equal(voice.now(), null, "받자마자 시작하지 않는다");
  await pass(1.5);
  assert.equal(nodes[0].from, 1);
  const quiet = voice.now()!;
  assert.equal(quiet.at, 0.5);
  assert.equal(quiet.level, 0, "소리가 조용한 동안에는 입을 다문다");
  assert.equal(quiet.emotion, "neutral");
  assert.equal(quiet.sentence, "모자는 없어요.");
  await pass(3);
  const loud = voice.now()!;
  assert.ok(loud.level > 0.5);
  assert.equal(loud.emotion, "happy");
  assert.equal(loud.sentence, "대신 깃이 높아요!");
  await pass(0.6);
  assert.equal(voice.now(), null);
});

test("T-315-9 늦게 들리는 이어폰에서는 입과 자막도 그만큼 늦춘다", async () => {
  const { voice, context, pass } = fakeAudio();
  context.outputLatency = 0.3;
  voice.say(line("1", [4], 0));
  await settle();
  await pass(0.2);
  assert.equal(voice.now(), null);
  await pass(0.2);
  assert.ok(Math.abs(voice.now()!.at - 0.1) < 0.001);
});

test("T-315-10 긴 말의 뒤쪽 소리는 앞쪽이 끝난 자리에 바로 잇고, 다음 말은 겹치지 않는다", async () => {
  const { voice, nodes, pass } = fakeAudio();
  voice.say(line("1", [2, 3], 0));
  voice.say(line("2", [2], 4_800));
  await settle();
  await pass(0.1);
  assert.deepEqual(
    nodes.map(({ from }) => from),
    [0, 2, 5],
  );
});

test("T-315-10 말을 끊으면 그 자리에서 소리, 입, 자막이 함께 멈춘다", async () => {
  const { voice, nodes, pass } = fakeAudio();
  voice.say(line("1", [6], 0));
  await settle();
  await pass(3.5);
  assert.ok(voice.now()!.sounding);
  voice.cut({ lineId: "1", stopAfterMs: 4_000 });
  assert.equal(nodes[0].until, 4);
  await pass(0.6);
  assert.equal(voice.now(), null);

  // 받기 전에 끊긴 말
  voice.say(line("2", [6], 1_000));
  voice.cut({ lineId: "2", stopAfterMs: 1_500 });
  await settle();
  assert.equal(nodes[1].until - nodes[1].from, 1.5);
});

test("T-315-11 브라우저가 소리를 막은 동안에는 아무것도 움직이지 않고, 누르면 지금 하는 말의 그 자리부터 이어진다", async () => {
  const { voice, nodes, pass, unlock } = fakeAudio("suspended");
  voice.say(line("1", [4], 0));
  voice.say(line("2", [6], 5_000));
  await pass(7);
  assert.equal(voice.now(), null);
  assert.equal(nodes.length, 0);
  await unlock();
  await pass(0.1);
  assert.equal(nodes.length, 1, "지나간 말은 틀지 않는다");
  assert.equal(voice.now()!.line.id, "2");
  assert.ok(Math.abs(voice.now()!.at - 2.1) < 0.01);
});

test("T-315-12 소리를 받지 못한 말은 자막만 나오고 입은 움직이지 않는다", async () => {
  const { voice, pass } = fakeAudio();
  voice.say({
    ...line("1", [4], 0),
    sounds: [{ url: "없음", ms: 4_000 }],
  });
  voice.say({ ...line("2", [], 5_000), durationMs: 2_000 });
  await settle();
  await pass(3);
  for (const id of ["1", "2"]) {
    const now = voice.now()!;
    assert.equal(now.line.id, id);
    assert.equal(now.sounding, false);
    assert.equal(now.level, 0);
    await pass(3);
  }
});

test("T-315-12 미리 받아 둔 소리는 다시 받지 않고, 같은 말이 또 와도 한 번만 한다", async () => {
  const { voice, asked, nodes } = fakeAudio();
  voice.preload(["3", "4", "5"]);
  await settle();
  voice.say(line("1", [4], 0));
  voice.say(line("1", [4], -200));
  await settle();
  assert.deepEqual(asked, ["3", "4", "5"]);
  assert.equal(nodes.length, 1);
});
