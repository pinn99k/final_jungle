import type { Emotion, HostCut, HostLine } from "../api/hostLines";
import { fromSound, lipsAt, type Lips } from "./host/lips.ts";

/** 말을 문장으로 나누고, 글자 수에 맞춰 문장마다 시작할 때(0~1)를 정한다. */
export function sentences(text: string) {
  const parts = text.split(/(?<=[.?!])\s+/).filter(Boolean);
  const total = parts.reduce((sum, part) => sum + part.length, 0);
  let before = 0;
  return parts.map((part) => {
    const from = before / total;
    before += part.length;
    return { text: part, from };
  });
}

/** 지금 이 순간의 진행자. 소리, 입, 표정, 자막이 모두 이 값 하나로 움직인다. */
export type Moment = {
  line: HostLine;
  /** 이 말을 시작한 뒤로 손님의 귀에 들린 시간(초). */
  at: number;
  /** 소리가 나고 있는지. 자막만 있는 말에서는 입을 움직이지 않는다. */
  sounding: boolean;
  /** 입 벌림과 입 모양. 소리가 없으면 0이다. */
  level: number;
  wide: number;
  emotion: Emotion;
  /** 지금 말하는 문장. */
  sentence: string;
};

export type HostVoice = ReturnType<typeof createHostVoice>;

type Part = { from: number; lips: Lips };

type Entry = {
  line: HostLine;
  /** 시작할 때(clock의 ms). 두 시계를 잇는 데만 쓴다. */
  due: number;
  /** 끊을 곳(초). */
  cut?: number;
  /** 소리의 시계에서 시작한 때. 정해지기 전에는 없다. */
  start?: number;
  end: number;
  parts: Part[];
  nodes: AudioBufferSourceNode[];
  gain?: GainNode;
  /** 소리 크기. 기운이 없을 때는 작게 말한다. */
  loud: number;
};

/** 용수철로 움직이는 입이 소리보다 늦지 않게, 이만큼(초) 앞의 소리를 보고 벌린다. host/puppet의 open이 따라오는 데 걸리는 시간이다. */
const LIPS_AHEAD = 0.055;
/** 소리를 이보다 늦게 받았으면(초) 처음부터 틀지 않고 그만큼 건너뛴다. 방송보다 자꾸 늦어지지 않게 한다. */
const SKIP = 1;
/** 소리를 이만큼(ms) 기다려도 못 받으면 자막만 보인다. */
const WAIT_MS = 4_000;
/** 끊긴 말이 뚝 하고 튀지 않게 줄이는 시간(초). */
const FADE = 0.03;
/** 임시. 받아 둔 소리의 수. 하나가 50KB쯤이다. */
const KEEP = 150;
/** 블루투스 이어폰처럼 늦게 들리는 기기도 이보다 늦지는 않다(초). */
const LONGEST_LATENCY = 0.6;

/** 받아 둔 소리. 푼 소리는 스무 배쯤 커서 받은 그대로 둔다. */
function createStore(fetchSound: (url: string) => Promise<ArrayBuffer>) {
  const have = new Map<string, Promise<ArrayBuffer>>();
  const waiting: string[] = [];
  let working = 0;
  const get = (url: string) => {
    const before = have.get(url);
    if (before) {
      // 방금 쓴 것이 뒤로 가야 오래된 것부터 버린다.
      have.delete(url);
      have.set(url, before);
      return before;
    }
    const asked = fetchSound(url);
    have.set(url, asked);
    // 못 받은 것은 잊어야 다음에 다시 받는다.
    asked.catch(() => have.delete(url));
    for (const old of have.keys()) {
      if (have.size <= KEEP) break;
      have.delete(old);
    }
    return asked;
  };
  const work = async () => {
    working++;
    for (let url = waiting.shift(); url; url = waiting.shift())
      await get(url).catch(() => {});
    working--;
  };
  return {
    get,
    preload: (urls: string[]) => {
      waiting.push(...urls.filter((url) => !have.has(url)));
      // 지금 할 말의 소리를 받는 데 방해되지 않게 둘씩만 받는다.
      while (working < 2 && waiting.length > 0) void work();
    },
  };
}

async function fetchSound(url: string) {
  const answer = await fetch(url);
  if (!answer.ok) throw new Error(`소리 ${answer.status}`);
  return answer.arrayBuffer();
}

/**
 * AI 진행자의 목소리. 소리를 트는 시계(AudioContext) 하나로 입, 표정, 자막까지 정한다. 시계가 멈추면 모두 멈춘다.
 * @param clock 소식을 받은 때를 세는 시계(ms)
 */
export function createHostVoice(
  context: AudioContext,
  fetching = fetchSound,
  clock = () => performance.now(),
) {
  const store = createStore(fetching);
  const master = context.createGain();
  master.connect(context.destination);
  let entries: Entry[] = [];
  /** 소리를 받는 동안 다음 말이 앞지르지 않게 한 줄로 세운다. */
  let turn: Promise<void> = Promise.resolve();
  let closed = false;
  const seen: string[] = [];

  /** 기기가 소리를 받아서 귀에 들려주기까지 걸리는 시간. */
  const latency = () =>
    Math.min(
      LONGEST_LATENCY,
      (context.baseLatency || 0) + (context.outputLatency || 0),
    );

  async function decode(url: string) {
    const bytes = await Promise.race([
      store.get(url),
      new Promise<never>((_, reject) =>
        setTimeout(() => reject(new Error("소리가 늦음")), WAIT_MS),
      ),
    ]);
    // 풀면 받은 것이 비워진다. 다시 쓸 수 있게 베껴서 푼다.
    return context.decodeAudioData(bytes.slice(0));
  }

  function put(entry: Entry, sound: AudioBuffer, from: number) {
    const start = entry.start!;
    entry.gain ??= (() => {
      const gain = context.createGain();
      gain.gain.value = entry.loud;
      gain.connect(master);
      return gain;
    })();
    const node = context.createBufferSource();
    node.buffer = sound;
    node.connect(entry.gain);
    const at = start + from;
    const late = Math.max(0, context.currentTime - at);
    if (late < sound.duration) node.start(Math.max(at, 0), late);
    entry.nodes.push(node);
    entry.parts.push({
      from,
      lips: fromSound(sound.getChannelData(0), sound.sampleRate),
    });
    entry.end = Math.max(entry.end, start + from + sound.duration);
  }

  /** 소리의 시계에서 언제 시작할지 정한다. 앞의 말이 끝난 뒤라야 한다. */
  function place(entry: Entry) {
    const now = context.currentTime;
    const wanted = now + (entry.due - clock()) / 1000;
    const free = Math.max(
      ...entries.map((e) => (e.start === undefined ? -Infinity : e.end)),
    );
    const late = now - wanted;
    // 조금 늦은 말은 처음부터, 많이 늦은 말은 방송을 따라잡게 지금 자리부터 한다.
    entry.start = Math.max(
      late > 0 && late <= SKIP ? now + 0.01 : wanted,
      free,
    );
    entry.end = entry.start;
  }

  /** 끊을 곳이 정해졌으면 소리도 거기서 멈춘다. */
  function trim(entry: Entry) {
    if (entry.cut === undefined || entry.start === undefined) return;
    const stop = Math.max(entry.start + entry.cut, context.currentTime);
    if (stop >= entry.end) return;
    entry.end = stop;
    entry.gain?.gain.setValueAtTime(entry.loud, Math.max(0, stop - FADE));
    entry.gain?.gain.linearRampToValueAtTime(0, stop);
    entry.nodes.forEach((node) => node.stop(stop));
  }

  async function play(entry: Entry) {
    // 손님이 아직 누르지 않아 시계가 서 있으면, 풀릴 때 남은 말부터 이어 간다.
    await running();
    if (closed || over(entry)) return;
    const [first, ...others] = entry.line.sounds;
    const sound = first && (await decode(first.url).catch(() => null));
    if (closed || over(entry)) return;
    place(entry);
    if (!sound) {
      entry.end = entry.start! + entry.line.durationMs / 1000;
      trim(entry);
      return;
    }
    put(entry, sound, 0);
    trim(entry);
    // 긴 말의 뒤쪽은 앞쪽을 트는 동안 받는다. 앞쪽이 끝난 바로 그 자리에 잇는다.
    let from = sound.duration;
    for (const { url } of others) {
      const next = await decode(url).catch(() => null);
      if (closed || !next) return;
      put(entry, next, from);
      trim(entry);
      from += next.duration;
    }
  }

  /** 다 지나간 말. */
  const over = (entry: Entry) =>
    clock() >
    entry.due + Math.min(entry.line.durationMs, (entry.cut ?? Infinity) * 1000);

  function running() {
    if (context.state === "running") return Promise.resolve();
    return new Promise<void>((resolve) => {
      const check = () => {
        if (context.state !== "running" && !closed) return;
        context.removeEventListener("statechange", check);
        resolve();
      };
      context.addEventListener("statechange", check);
    });
  }

  return {
    preload: store.preload,

    say(line: HostLine) {
      // 방송을 다시 읽어 오면 하던 말이 또 온다.
      if (seen.includes(line.id)) return;
      seen.push(line.id);
      if (seen.length > 20) seen.shift();
      const entry: Entry = {
        line,
        due: clock() + line.startsInMs,
        end: 0,
        parts: [],
        nodes: [],
        loud: Math.min(1, 0.6 + 0.4 * line.energy),
      };
      line.sounds.forEach(({ url }) => void store.get(url).catch(() => {}));
      const heard = context.currentTime - 5;
      entries = [
        ...entries.filter((e) => e.start === undefined || e.end > heard),
        entry,
      ];
      turn = turn.then(() => play(entry)).catch(() => {});
    },

    cut({ lineId, stopAfterMs }: HostCut) {
      const entry = entries.find(({ line }) => line.id === lineId);
      if (!entry) return;
      entry.cut = stopAfterMs / 1000;
      trim(entry);
    },

    /**
     * 지금 귀에 들리는 것. 말하지 않는 동안은 null.
     * @param early 입은 이만큼(초) 앞의 소리를 본다
     */
    now(early = LIPS_AHEAD): Moment | null {
      const heard = context.currentTime - latency();
      const entry = entries.findLast(
        ({ start, end }) =>
          start !== undefined && start <= heard && heard < end,
      );
      if (!entry) return null;
      const { line, parts } = entry;
      const at = heard - entry.start!;
      const ahead = at + early;
      const part = parts.findLast(({ from }) => from <= ahead);
      const inside =
        part && ahead - part.from <= part.lips.seconds ? part : undefined;
      const mouth = inside
        ? lipsAt(inside.lips, ahead - inside.from)
        : { level: 0, wide: 0 };
      const total = line.durationMs / 1000;
      const said = sentences(line.text);
      return {
        line,
        at,
        sounding: parts.some(
          ({ from, lips }) => from <= at && at < from + lips.seconds,
        ),
        ...mouth,
        emotion:
          line.faces.findLast(({ atMs }) => atMs <= at * 1000)?.emotion ??
          "relaxed",
        sentence: (said.findLast(({ from }) => from * total <= at) ?? said[0])
          .text,
      };
    },

    mute(muted: boolean) {
      master.gain.setValueAtTime(muted ? 0 : 1, context.currentTime);
    },

    close() {
      closed = true;
      entries = [];
      void context.close().catch(() => {});
    },
  };
}
