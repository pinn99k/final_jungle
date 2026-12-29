import assert from "node:assert/strict";
import { mock, test } from "node:test";
import type { HostLine } from "../api/hostLines.ts";
import { rest, sentences, speak, type Trouble } from "./hostVoice.ts";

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

type Reading = {
  text: string;
  voice: { name: string } | null;
  onstart: () => void;
  onend: () => void;
};

/** 브라우저의 목소리를 흉내 낸다. 읽으라고 받은 말을 모아 두고, 시작과 끝은 시험이 정한다. */
function fakeVoices() {
  const queue: Reading[] = [];
  const voice = (name: string, localService: boolean) => ({
    name,
    lang: "ko-KR",
    localService,
  });
  const speechSynthesis = {
    getVoices: () => [voice("Google 한국의", false), voice("Heami", true)],
    speak: (reading: Reading) => queue.push(reading),
    cancel: mock.fn(),
  };
  Object.assign(globalThis, {
    window: { speechSynthesis, setInterval, clearInterval },
    SpeechSynthesisUtterance: class {
      text: string;
      constructor(text: string) {
        this.text = text;
      }
    },
  });
  return { queue, cancel: speechSynthesis.cancel };
}

const line = (text: string) =>
  ({
    id: text,
    text,
    audioUrl: null,
    startedAt: Date.now(),
    durationMs: 5_000,
  }) as HostLine;

test("T-315-10 목소리가 시작하지 못하면 기기에 있는 목소리로 한 번 더 읽고, 그래도 안 되면 알린다", (t) => {
  t.mock.timers.enable({ apis: ["setInterval", "Date"], now: 1_000 });
  const { queue, cancel } = fakeVoices();
  const troubles: Trouble[] = [];
  speak(line("모자는 없어요."), (trouble) => troubles.push(trouble));
  assert.equal(queue[0].voice?.name, "Google 한국의");

  t.mock.timers.tick(2_000);
  assert.equal(cancel.mock.callCount(), 1);
  assert.equal(queue.length, 2);
  assert.equal(queue[1].voice?.name, "Heami");

  t.mock.timers.tick(2_000);
  assert.deepEqual(troubles, ["mute"]);
  assert.equal(queue.length, 2);
});

test("T-315-10 앞의 말이 하던 문장을 마치는 동안은 막힌 것으로 보지 않는다", (t) => {
  t.mock.timers.enable({ apis: ["setInterval", "Date"], now: 1_000 });
  const { queue, cancel } = fakeVoices();
  const before = speak(line("모자는 없어요. 대신 깃이 높아요."), () => {});
  queue[0].onstart();
  before.yield();
  speak(line("무릎을 덮어요."), () => {});
  t.mock.timers.tick(5_000);
  assert.equal(cancel.mock.callCount(), 0);

  queue[0].onend();
  queue[1].onstart();
  t.mock.timers.tick(5_000);
  assert.deepEqual(
    queue.map(({ text }) => text),
    ["모자는 없어요.", "무릎을 덮어요."],
  );
});
