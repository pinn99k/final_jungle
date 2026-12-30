import assert from "node:assert/strict";
import { createRequire } from "node:module";
import { after, before, mock, test } from "node:test";
import { fileURLToPath } from "node:url";
import { JSDOM } from "jsdom";
import { act, createElement } from "react";
import { createMemoryRouter, RouterProvider } from "react-router";
import { createServer, type ViteDevServer } from "vite";

/*
 * 진짜 HostControls를 띄우고 실시간 연결과 영상의 이벤트, 시간을 넣어 본다. 가짜인 것은 서버의 답, 실시간 연결의 전송(realtime.ts),
 * 송출 SDK, 카메라와 마이크다.
 */

const FIRST = { id: 1, word: "첫째말" };
const SECOND = { id: 2, word: "둘째말" };
type Caught = typeof FIRST;
/** 걸린 말이 있는지 물었을 때 서버가 하는 일. */
type Reading = "성공" | "늦음" | "계속 실패" | "30초 뒤 성공";

/** 보통 답이 오는 데 걸리는 시간. */
const ANSWER_MS = 50;
const LATE_MS = 8_000;
const RECOVER_MS = 33_000;
const SLOW = "확인하지 못해 잠시 껐어요";
const GAVE_UP = "확인하지 못해 소리를 켰어요";
const CANNOT_HEAR = "말을 확인할 수 없어요. 이어지지 않으면 30초";

type Sender = {
  connected: boolean;
  muted: boolean;
  emit: (event: string, state?: string) => void;
};

let vite: ViteDevServer;
let clock: { tick: (ms: number) => void; uninstall: () => void };
let studio: { HostControls: Parameters<typeof createElement>[0] };
let queries: typeof import("../api/queries");
let QueryClientProvider: typeof import("@tanstack/react-query").QueryClientProvider;
let createRoot: typeof import("react-dom/client").createRoot;

const track = (kind: string, facingMode?: string) => ({
  kind,
  muted: false,
  readyState: "live",
  getSettings: () => ({ facingMode }),
  addEventListener() {},
  removeEventListener() {},
  stop() {
    this.readyState = "ended";
  },
});

type Track = ReturnType<typeof track>;
class FakeStream {
  id = crypto.randomUUID();
  tracks: Track[];
  constructor(tracks: Track[]) {
    this.tracks = tracks;
  }
  getTracks = () => this.tracks;
  getAudioTracks = () => this.tracks.filter((t) => t.kind === "audio");
  getVideoTracks = () => this.tracks.filter((t) => t.kind === "video");
  addTrack(t: Track) {
    this.tracks.push(t);
  }
  removeTrack(t: Track) {
    this.tracks = this.tracks.filter((each) => each !== t);
  }
}

before(async () => {
  const dom = new JSDOM("<!doctype html><div id=root></div>", {
    url: "http://localhost/",
    pretendToBeVisual: true,
  });
  const { window } = dom;
  Object.defineProperty(window, "isSecureContext", { value: true });
  window.document.cookie = "XSRF-TOKEN=t";
  window.HTMLMediaElement.prototype.play = async () => {};
  // jsdom에 없다.
  window.HTMLDialogElement.prototype.close = () => {};
  const put = (name: string, value: unknown) =>
    Object.defineProperty(globalThis, name, {
      value,
      configurable: true,
      writable: true,
    });
  for (const name of [
    "document",
    "location",
    "localStorage",
    "sessionStorage",
    "HTMLElement",
    "Node",
  ]) {
    put(name, window[name as keyof typeof window]);
  }
  put("window", window);
  put("MediaStream", FakeStream);
  put("navigator", {
    userAgent: "node",
    mediaDevices: {
      getUserMedia: async ({ audio }: MediaStreamConstraints) =>
        new FakeStream(
          audio
            ? [track("audio"), track("video", "user")]
            : [track("video", "environment")],
        ),
      addEventListener() {},
      removeEventListener() {},
      enumerateDevices: async () => [],
    },
  });
  put("IS_REACT_ACT_ENVIRONMENT", true);
  put(
    "ResizeObserver",
    class {
      observe() {}
      unobserve() {}
      disconnect() {}
    },
  );
  put(
    "AudioContext",
    class {
      state = "running";
      destination = {};
      audioWorklet = { addModule: async () => {} };
      resume = async () => {};
      close = async () => {};
      createMediaStreamSource = () => ({ connect() {} });
      createAnalyser = () => ({ fftSize: 8, getFloatTimeDomainData() {} });
    },
  );
  put(
    "AudioWorkletNode",
    class {
      port = {};
      connect() {}
    },
  );
  put(
    "WebSocket",
    class {
      onopen?: () => void;
      onmessage?: () => void;
      bufferedAmount = 0;
      constructor() {
        setTimeout(() => this.onopen?.());
      }
      send() {
        this.onmessage?.();
      }
      close() {
        now.speechClosed += 1;
      }
    },
  );
  put("fetch", (url: string, init?: RequestInit) => now.answer(url, init));
  put("fake", {
    openRealtime: (_: number, options: Listener) => now.listen(options),
    create: () => now.openSender(),
  });
  mock.method(console, "error", () => {});

  const fakes: Record<string, string> = {
    "./realtime":
      "export const openRealtime = (...all) => globalThis.fake.openRealtime(...all);",
    "amazon-ivs-web-broadcast":
      "export const isSupported = () => true;" +
      "export const create = () => globalThis.fake.create();" +
      "export const BroadcastClientEvents = { ERROR: 'error', CONNECTION_STATE_CHANGE: 'state' };",
  };
  vite = await createServer({
    root: fileURLToPath(new URL("../..", import.meta.url)),
    configFile: false,
    logLevel: "error",
    server: { middlewareMode: true, hmr: false, ws: false, watch: null },
    optimizeDeps: { noDiscovery: true },
    // 이 이름이 진짜 모듈로 가지 않고 아래의 가짜로 가게 한다.
    ssr: { noExternal: ["amazon-ivs-web-broadcast"] },
    plugins: [
      {
        name: "fakes",
        enforce: "pre",
        resolveId: (source) => (source in fakes ? `\0fake:${source}` : null),
        load: (id) =>
          id.startsWith("\0fake:") ? fakes[id.slice("\0fake:".length)] : null,
      },
    ],
  });
  // window가 없을 때 불러오면 Query가 서버인 줄 알고 다시 묻지 않는다.
  ({ QueryClientProvider } = await import("@tanstack/react-query"));
  ({ createRoot } = await import("react-dom/client"));
  studio = (await vite.ssrLoadModule(
    "/src/studio/HostControls.tsx",
  )) as typeof studio;
  queries = (await vite.ssrLoadModule("/src/api/queries.ts")) as typeof queries;

  // 처음 불러올 때만 파일을 읽느라 진짜 시간이 걸린다.
  await vite.ssrLoadModule("amazon-ivs-web-broadcast");

  // node:test의 가짜 시계는 performance.now를 바꾸지 않는다.
  clock = (
    createRequire(import.meta.url)("@sinonjs/fake-timers") as {
      install: (options: object) => typeof clock;
    }
  ).install({
    now: 1e6,
    toFake: [
      "setTimeout",
      "clearTimeout",
      "setInterval",
      "clearInterval",
      "Date",
      "performance",
    ],
  });
  for (const name of [
    "setTimeout",
    "clearTimeout",
    "setInterval",
    "clearInterval",
  ] as const) {
    Object.assign(window, { [name]: globalThis[name] });
  }
});
after(() => {
  clock.uninstall();
  return vite.close();
});

type Listener = {
  onNews: (news: { type: string; broadcastId: number; data: unknown }) => void;
  onChange: (connection: string) => void;
  onListening: () => void;
};

let now: Studio;

/** 진행 화면 하나와 그 서버. */
class Studio {
  /** 서버에 남은 걸린 말. */
  open: Caught[];
  version = 1;
  reading: Reading = "성공";
  /** "30초 뒤 성공"이 풀리는 때. */
  recoverAt = Infinity;
  speechToText: boolean;
  revision = 0;
  speechClosed = 0;
  listener!: Listener;
  sender!: Sender;
  videoInputs = new Map<string, Track>();
  live = true;
  videoLost = false;
  joinedAt = performance.now();
  /** 화면이 받은 답과 소식. at은 답이면 물은 때, 소식이면 받은 때다. */
  told: { at: number; version: number; open: Caught[] }[] = [];
  /** 마지막으로 답이 온 때. */
  answeredAt = 0;
  asked = 0;
  /** 방송 상태와, 이 창이 영상을 보내거나 말을 확인하려고 받은 것. */
  status = "LIVE";
  taken: string[] = [];
  released: unknown[] = [];
  leaked: string[] = [];
  root = createRoot(document.getElementById("root")!);

  constructor(open: Caught[], speechToText = true) {
    this.open = open;
    this.speechToText = speechToText;
  }

  data = () => ({
    version: this.version,
    released: null,
    open: this.open.map((each) => ({
      ...each,
      kind: "PROFANITY",
      reason: "까닭",
      advice: "고칠 말",
      spokenAt: "2026-12-29T00:00:00Z",
    })),
  });

  async answer(url: string, init?: RequestInit) {
    const ok = (data: unknown) =>
      new Response(JSON.stringify({ success: true, data, error: null }));
    if (url === "/api/broadcasts/1") {
      return ok({
        id: 1,
        title: "방송",
        status: this.status,
        companyNickname: "기업",
        startedAt: null,
        endsAt: null,
        endReason: null,
        playbackUrl: null,
        recorded: false,
        speechToText: this.speechToText,
        sound: { off: false, version: 0, note: null },
        notice: null,
        current: null,
        products: [],
      });
    }
    if (/\/(ingest|speech-ticket)$/.test(url)) this.taken.push(url);
    if (url.endsWith("/ingest")) return ok({ endpoint: "e", streamKey: "k" });
    if (url.endsWith("/speech-ticket")) {
      return ok(this.speechToText ? { ticket: "t" } : null);
    }
    if (url.endsWith("/speech-listening"))
      return ok({
        listening: this.speechToText,
        speechToText: this.speechToText,
        revision: this.revision,
      });
    if (url.endsWith("/speech-warnings/release")) {
      const { ids } = JSON.parse(String(init?.body)) as { ids: number[] };
      this.released.push(JSON.parse(String(init?.body)));
      this.change(this.open.filter(({ id }) => !ids.includes(id)));
      return ok(this.data());
    }
    if (url.endsWith("/speech-warnings")) {
      this.asked += 1;
      const at = performance.now();
      const { version, open } = this;
      const answer = ok(this.data());
      const wait = this.reading === "늦음" ? LATE_MS : ANSWER_MS;
      await new Promise((done) => setTimeout(done, wait));
      if (
        this.reading !== "늦음" &&
        this.reading !== "성공" &&
        at < this.recoverAt
      ) {
        throw new Error("닿지 않음");
      }
      // 다시 잇기 전에 물은 답은 화면이 버려야 한다.
      if (at >= this.joinedAt) this.told.push({ at, version, open });
      this.answeredAt = performance.now();
      return answer;
    }
    return new Response("{}", { status: 404 });
  }

  /** 서버의 걸린 말이 바뀐다. 실시간 연결이 끊겨 있으면 소식은 가지 않는다. */
  change(open: Caught[]) {
    this.open = open;
    this.version += 1;
    if (!this.live) return;
    this.told.push({ at: performance.now(), version: this.version, open });
    this.listener.onNews({
      type: "SPEECH_WARNINGS_CHANGED",
      broadcastId: 1,
      data: this.data(),
    });
  }

  listen(listener: Listener) {
    this.listener = listener;
    setTimeout(() => {
      listener.onChange("open");
      listener.onListening();
    });
    return { send: () => true, close() {} };
  }

  openSender() {
    const on = new Map<string, (state?: string) => void>();
    const sender: Sender = {
      connected: false,
      muted: false,
      emit: (event, state) => {
        sender.connected = state === "connected";
        // 이어진 순간 바로 소리가 나간다. 화면이 그 뒤에 끄면 늦다.
        if (sender.connected && this.videoLost && !sender.muted) {
          this.leaked.push("이어지는 순간에 샘");
        }
        on.get(event)?.(state);
      },
    };
    this.sender = sender;
    return {
      on: (event: string, handler: () => void) => on.set(event, handler),
      getAudioContext: () => ({ state: "running", resume: async () => {} }),
      getConnectionState: () => (sender.connected ? "connected" : "connecting"),
      addVideoInputDevice: async (stream: FakeStream, name: string) => {
        this.videoInputs.set(name, stream.getVideoTracks()[0]);
      },
      removeVideoInputDevice: (name: string) => this.videoInputs.delete(name),
      // 새로 넣은 소리는 켜져 있다.
      addAudioInputDevice: async () => {
        sender.muted = false;
      },
      disableAudio: () => {
        sender.muted = true;
      },
      enableAudio: () => {
        sender.muted = false;
      },
      startBroadcast: async () => {
        // 끊겨서 새로 만든 것은 rejoinVideo가 이을 때 이어진다.
        if (!this.videoLost) {
          setTimeout(() => sender.emit("state", "connected"));
        }
      },
      delete: () => {
        sender.connected = false;
      },
    };
  }

  loseLive() {
    this.live = false;
    this.listener.onChange("lost");
  }
  joinLive() {
    this.live = true;
    this.joinedAt = performance.now();
    this.listener.onChange("open");
    this.listener.onListening();
  }
  /** 잠깐 끊기면 disconnected, SDK가 포기하면 failed다. failed이면 화면이 3초 뒤에 새로 만든다. */
  loseVideo(state: "disconnected" | "failed" = "disconnected") {
    this.videoLost = true;
    this.sender.emit("state", state);
  }
  joinVideo() {
    this.joinedAt = performance.now();
    this.sender.emit("state", "connected");
    this.videoLost = false;
  }

  /** 다시 이은 뒤에 물어서 알게 된 것. 없으면 undefined. */
  sure = () =>
    this.told
      .filter(({ at }) => at >= this.joinedAt)
      .sort((a, b) => b.version - a.version)[0]?.open;
  text = () => document.body.textContent ?? "";
}

const run = (change: () => void) =>
  act(async () => {
    change();
  });

/** 시간을 보내며 0.5초마다 규칙을 본다. 칸마다의 기대와 따로, 어느 순간에도 어기면 안 되는 것이다. */
async function pass(ms: number, where: string) {
  for (let left = ms; left > 0; left -= 500) {
    await run(() => clock.tick(500));
    const since = performance.now() - now.joinedAt;
    const at = `${where} (이은 뒤 ${since / 1000}초)`;
    assert.deepEqual(now.leaked, [], at);
    if (now.videoLost || !now.sender.connected || since < 500) continue;
    // Query는 답이 온 다음 순간에 화면에 알린다.
    if (now.answeredAt === performance.now()) continue;
    const sure = now.sure();
    if (sure) {
      assert.equal(now.sender.muted, sure.length > 0, `${at} 확인한 대로`);
    } else if (since < 30_000) {
      assert.equal(now.sender.muted, true, `${at} 확인하기 전에 켜졌다`);
    } else if (since > 30_500) {
      assert.equal(now.sender.muted, false, `${at} 30초 넘게 꺼져 있다`);
    }
  }
}

async function open(caught: Caught[], speechToText = true, status = "LIVE") {
  // 앞의 시험이 중간에 실패했어도 그 화면이 남지 않게 여기서 닫는다.
  if (now) await run(() => now.root.unmount());
  queries.queryClient.clear();
  now = new Studio(caught, speechToText);
  now.status = status;
  const element = createElement(studio.HostControls, {
    id: 1,
    title: "방송",
    initialStatus: status,
    monitoring: false,
  } as object);
  const router = createMemoryRouter([{ path: "/", element }]);
  await run(() =>
    now.root.render(
      createElement(
        QueryClientProvider,
        { client: queries.queryClient },
        createElement(RouterProvider, { router }),
      ),
    ),
  );
  // 카메라, 송출 모듈, 실시간 연결이 차례로 준비된다.
  for (let i = 0; i < 6; i += 1) await run(() => clock.tick(500));
  if (status === "LIVE") assert.equal(now.sender.connected, true);
}

/** 소리와 화면 글. */
function look(where: string, off: boolean, shown: Caught[], text?: string) {
  assert.equal(now.sender.muted, off, `${where} 소리`);
  for (const { word } of [FIRST, SECOND]) {
    const has = shown.some((each) => each.word === word);
    assert.equal(now.text().includes(word), has, `${where} 경고 ${word}`);
  }
  for (const each of [SLOW, GAVE_UP, CANNOT_HEAR]) {
    assert.equal(now.text().includes(each), each === text, `${where} ${each}`);
  }
}

type Step =
  "실시간 끊김" | "영상 끊김" | "영상 실패" | "실시간 이음" | "영상 이음";
const STEPS: Record<Step, () => void> = {
  "실시간 끊김": () => now.loseLive(),
  "영상 끊김": () => now.loseVideo(),
  "영상 실패": () => now.loseVideo("failed"),
  "실시간 이음": () => now.joinLive(),
  "영상 이음": () => now.joinVideo(),
};

/** 한 줄이 한 순서다. "/"에서 5초를 보내고, "*"에서 서버의 걸린 말이 바뀐다. "+"로 이은 것은 같은 순간이다. */
const ORDERS = [
  "실시간 끊김/*/실시간 이음",
  "영상 끊김/*/영상 이음",
  "영상 실패/*/영상 이음",
  "실시간 끊김/영상 끊김/*/실시간 이음/영상 이음",
  "실시간 끊김/영상 끊김/*/영상 이음/실시간 이음",
  "영상 끊김/실시간 끊김/*/실시간 이음/영상 이음",
  "영상 끊김/실시간 끊김/*/영상 이음/실시간 이음",
  "영상 실패/실시간 끊김/*/영상 이음/실시간 이음",
  "실시간 끊김/영상 끊김/*/실시간 이음+영상 이음",
  "실시간 끊김/실시간 이음/실시간 끊김/*/실시간 이음",
  "영상 끊김/영상 이음/영상 끊김/*/영상 이음",
  "실시간 끊김/영상 끊김/영상 이음/*/실시간 이음/영상 끊김/영상 이음",
];

const SERVER: [string, Caught[], Caught[]][] = [
  ["경고 없음, 그대로", [], []],
  ["경고 없음, 생김", [], [FIRST]],
  ["경고 있음, 그대로", [FIRST], [FIRST]],
  ["경고 있음, 풀림", [FIRST], []],
  ["경고 있음, 하나 더 생김", [FIRST], [FIRST, SECOND]],
];

const READINGS: Reading[] = ["성공", "늦음", "계속 실패", "30초 뒤 성공"];

for (const order of ORDERS) {
  test(`T-225-11 끊김과 이어짐의 표: ${order}`, async (t) => {
    for (const [server, earlier, later] of SERVER) {
      for (const reading of READINGS) {
        const cell = `[${server}] [이은 뒤 읽기 ${reading}]`;
        await t.test(cell, async () => {
          await open(earlier);
          now.reading = reading;
          const parts = order.split("/");
          for (const [i, part] of parts.entries()) {
            if (part === "*") {
              if (earlier !== later) await run(() => now.change(later));
            } else {
              await run(() =>
                part.split("+").forEach((step) => STEPS[step as Step]()),
              );
            }
            if (i < parts.length - 1) await pass(5_000, cell);
          }
          if (reading === "30초 뒤 성공") {
            now.recoverAt = now.joinedAt + RECOVER_MS;
          }

          // 이은 뒤로 아직 묻지 못한 동안 보이는 것은 그 전에 알던 것이다.
          const old = () =>
            now.told.toSorted((a, b) => b.version - a.version)[0].open;
          const waiting = (at: string) =>
            look(
              `${cell} ${at}`,
              true,
              old(),
              old().length > 0 ? CANNOT_HEAR : SLOW,
            );
          if (reading === "성공") {
            await pass(1_000, cell);
            look(`${cell} 1초`, later.length > 0, later);
            await pass(34_000, cell);
            look(`${cell} 35초`, later.length > 0, later);
          } else if (reading === "늦음") {
            await pass(5_000, cell);
            waiting("5초");
            await pass(5_000, cell);
            look(`${cell} 10초`, later.length > 0, later);
          } else {
            await pass(5_000, cell);
            waiting("5초");
            await pass(24_500, cell);
            waiting("29.5초");
            await pass(1_500, cell);
            look(`${cell} 31초`, false, [], GAVE_UP);
            await pass(14_000, cell);
            // 켰다는 글은 10초 뒤에 사라진다. 뒤늦게 읽어 걸린 말이 있으면 다시 끈다.
            const known = reading === "계속 실패" ? [] : later;
            look(`${cell} 45초`, known.length > 0, known);
          }
          assert.deepEqual(
            now.released,
            [],
            `${cell} 서버의 경고를 풀지 않는다`,
          );
        });
      }
    }
  });
}

test("T-334-1 음소거 중 카메라를 바꿔도 송출과 음성 확인을 유지한다", async () => {
  await open([FIRST]);
  const { sender, videoInputs } = now;
  const taken = [...now.taken];
  look("전환 전", true, [FIRST]);
  const flip = document.querySelector<HTMLButtonElement>(
    'button[aria-label="카메라를 후면으로 전환"]',
  );
  assert.ok(flip);
  await run(() => flip.click());
  assert.deepEqual(
    [...videoInputs.values()].map((t) => t.getSettings().facingMode),
    ["environment"],
  );
  assert.equal(now.sender, sender);
  assert.deepEqual(now.taken, taken);
  look("전환 후", true, [FIRST]);
  await run(() => now.change([]));
  await pass(1_000, "경고 해제");
  look("경고 해제", false, []);
});

test("T-225-11 영상이 먼저 돌아오면, 끊긴 직후에 받은 답이 있어도 새로 묻고 소리를 켠다", async () => {
  await open([]);
  await run(() => now.loseVideo());
  await pass(2_000, "영상만 끊김");
  await run(() => now.loseLive());
  await run(() => now.change([FIRST]));
  await pass(2_000, "둘 다 끊김");
  const asked = now.asked;
  await run(() => now.joinVideo());
  await pass(1_000, "영상이 먼저 돌아옴");
  assert.ok(now.asked > asked, "새로 물었다");
  look("영상이 먼저 돌아옴", true, [FIRST], CANNOT_HEAR);
});

test("T-225-11 이은 뒤 30초 동안 읽지 못하면, 끊기기 전에 본 경고가 있어도 알리고 켠다", async () => {
  await open([FIRST]);
  look("끊기기 전", true, [FIRST]);
  await run(() => now.loseLive());
  await run(() => now.change([]));
  now.reading = "계속 실패";
  await pass(2_000, "끊긴 사이에 풀림");
  await run(() => now.joinLive());
  await pass(32_000, "읽기만 실패");
  look("32초", false, [], GAVE_UP);
  // 그 뒤에 새로 걸린 말은 소식으로 알고 다시 끈다.
  await run(() => now.change([SECOND]));
  await pass(1_000, "새로 걸림");
  look("새로 걸림", true, [SECOND]);
});

test("T-225-11 다시 잇기 전에 물은 답은 늦게 와도 쓰지 않는다", async () => {
  await open([]);
  now.reading = "늦음";
  await run(() => now.loseVideo());
  await run(() => now.joinVideo());
  await pass(4_000, "첫 물음이 가는 중");
  await run(() => now.loseVideo());
  await run(() => now.loseLive());
  await run(() => now.change([FIRST]));
  await pass(1_000, "끊긴 사이에 걸림");
  await run(() => now.joinVideo());
  // 첫 물음의 답(걸린 말 없음)은 3초 뒤에 온다. 둘째 물음의 답은 8초 뒤다.
  await pass(5_000, "옛 답이 옴");
  look("옛 답이 옴", true, [], SLOW);
  await pass(4_000, "새 답이 옴");
  look("새 답이 옴", true, [FIRST], CANNOT_HEAR);
});

test("T-225-11 걸린 채로 오래 끊겨 켠 뒤에 다시 이어지고 읽지 못해도 30초 넘게 꺼지지 않는다", async () => {
  await open([FIRST]);
  now.reading = "계속 실패";
  await run(() => now.loseLive());
  for (let i = 0; i < 59; i += 1) await run(() => clock.tick(500));
  look("29.5초", true, [FIRST], CANNOT_HEAR);
  for (let i = 0; i < 3; i += 1) await run(() => clock.tick(500));
  look("31초", false, [], GAVE_UP);
  assert.deepEqual(now.released, [{ ids: [1], lost: true }]);
  await run(() => now.joinLive());
  await pass(45_000, "다시 이음");
  look("다시 이은 지 45초", false, []);
});

test("T-225-11 이은 뒤 확인하지 못한 동안 '잘못 걸렸어요'를 눌러도, 그사이 걸린 말이 있는지 알 때까지 켜지 않는다", async () => {
  await open([FIRST]);
  now.reading = "계속 실패";
  await run(() => now.loseLive());
  await run(() => now.change([FIRST, SECOND]));
  await run(() => now.joinLive());
  await pass(5_000, "읽기 실패");
  const button = [...document.querySelectorAll("button")].find(
    ({ textContent }) => textContent === "잘못 걸렸어요",
  );
  await run(() => button?.click());
  await pass(1_000, "버튼을 누름");
  look("누른 뒤", true, [SECOND]);
  assert.deepEqual(now.released, [{ ids: [1], lost: false }]);
});

test("T-225-12 말을 듣지 않는 서버에서는 끊겼다 이어지고 읽지 못해도 소리를 끄지 않는다", async () => {
  await open([], false);
  now.reading = "계속 실패";
  for (const step of [
    "실시간 끊김",
    "실시간 이음",
    "영상 끊김",
    "영상 이음",
  ] as const) {
    await run(STEPS[step]);
    for (let i = 0; i < 10; i += 1) {
      await run(() => clock.tick(500));
      look(step, false, []);
    }
  }
});

test("T-127-4 미리 열어 둔 창은 다른 창에서 켠 방송의 영상을 보내지도 말을 확인하지도 않는다", async () => {
  await open([], true, "SCHEDULED");
  now.status = "LIVE";
  await run(() =>
    now.listener.onNews({
      type: "BROADCAST_STARTED",
      broadcastId: 1,
      data: { playbackUrl: null },
    }),
  );
  for (let i = 0; i < 10; i += 1) await run(() => clock.tick(500));
  assert.ok(now.text().includes("다른 창에서 방송을 시작했어요"));
  assert.deepEqual(now.taken, []);
});

test("T-386-3 운영자가 끄면 감지만 멈추고 다시 켜면 새 표로 이어진다", async () => {
  await open([]);
  const tickets = () =>
    now.taken.filter((path) => path.endsWith("/speech-ticket")).length;
  assert.equal(tickets(), 1);
  assert.ok(now.text().includes("욕설 감지 중"));
  now.speechToText = false;
  now.revision++;
  for (let i = 0; i < 14; i++) await run(() => clock.tick(500));
  assert.equal(now.speechClosed, 1);
  assert.equal(now.sender.connected, true);
  assert.equal(tickets(), 1);
  assert.ok(now.text().includes("욕설 감지 꺼짐"));
  now.speechToText = true;
  now.revision++;
  for (let i = 0; i < 14; i++) await run(() => clock.tick(500));
  assert.equal(tickets(), 2);
  assert.ok(now.text().includes("욕설 감지 중"));
  assert.equal(now.sender.connected, true);
  // 조회 사이에 껐다 켜서 켜짐만 보이더라도 앞의 표로는 들을 수 없다.
  now.revision += 2;
  for (let i = 0; i < 14; i++) await run(() => clock.tick(500));
  assert.equal(tickets(), 3);
  assert.equal(now.speechClosed, 2);
  assert.equal(now.sender.connected, true);
});
