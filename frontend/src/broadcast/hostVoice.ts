import type { HostLine } from "../api/hostLines";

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

/** 늦게 들어왔거나 도중에 소리를 켰을 때, 앞에서 한 말은 건너뛰고 남은 말만 돌려준다. */
export function rest(text: string, played: number) {
  if (played <= 0.05) return text;
  if (played >= 1) return "";
  const space = text.indexOf(" ", Math.floor(text.length * played));
  return space < 0 ? "" : text.slice(space + 1);
}

/** 소리를 못 낸 까닭. blocked는 아직 누르지 않아 브라우저가 막은 것, mute는 읽어 주는 목소리가 없는 브라우저다. */
export type Trouble = "blocked" | "mute";

export type Speaking = {
  /** 바로 멈춘다. */
  stop: () => void;
  /** 다음 말이 시작됐다. 하던 문장이 있으면 그것만 마친다. */
  yield: () => void;
  /** 말을 시작한 때부터 이만큼(ms) 지난 곳에서 멈춘다. */
  stopAfter: (ms: number) => void;
};

// 소리를 내는 요소는 하나만 쓴다. 아이폰은 손님이 누를 때 한 번 재생한 요소만 그 뒤로 저절로 재생하게 둔다.
let player: HTMLAudioElement | undefined;

/** 손님이 화면을 누른 바로 그때 부른다. 그 뒤로는 누르지 않아도 소리가 난다. */
export function unlock() {
  player?.play().catch(() => {});
  window.speechSynthesis?.speak(new SpeechSynthesisUtterance(""));
}

/** 목소리 목록은 늦게 온다. 말하기 전에 한 번 불러 두면 첫말부터 한국어 목소리로 읽는다. */
export function loadVoices() {
  window.speechSynthesis?.getVoices();
}

/** 한마디를 소리로 낸다. 소리를 못 내면 까닭을 알린다. */
export function speak(
  line: HostLine,
  onTrouble: (trouble: Trouble) => void,
): Speaking {
  const late = Math.max(0, Date.now() - line.startedAt);
  return line.audioUrl
    ? play(line.audioUrl, late, onTrouble)
    : read(rest(line.text, late / line.durationMs), onTrouble);
}

function play(
  url: string,
  late: number,
  onTrouble: (trouble: Trouble) => void,
): Speaking {
  window.speechSynthesis?.cancel();
  const audio = (player ??= new Audio());
  let timer: number | undefined;
  audio.src = url;
  audio.currentTime = late > 300 ? late / 1000 : 0;
  audio.play().catch((error: Error) => {
    if (error.name === "NotAllowedError") onTrouble("blocked");
    // 다음 말로 넘어가며 멈춘 것은 잘못이 아니다.
    else if (error.name !== "AbortError")
      console.warn("진행자의 소리를 틀지 못함:", error.name);
  });
  const stop = () => {
    window.clearTimeout(timer);
    audio.pause();
  };
  return {
    stop,
    yield: stop,
    stopAfter: (ms) => {
      timer = window.setTimeout(stop, ms - audio.currentTime * 1000);
    },
  };
}

/** 미리 만든 소리가 없는 말은 브라우저의 한국어 목소리로 읽는다. 없는 기기에서는 자막만 나온다. */
function read(text: string, onTrouble: (trouble: Trouble) => void): Speaking {
  const synth = window.speechSynthesis;
  // 소리를 켠 적이 없으면 크롬은 막고, 막았다고 알리지 않을 때가 있다.
  const blocked =
    navigator.userActivation && !navigator.userActivation.hasBeenActive;
  if (blocked) onTrouble("blocked");
  else if (!synth) onTrouble("mute");
  // 읽는 빠르기는 목소리마다 달라서 때를 재지 않고, 문장 하나가 끝날 때마다 이어 갈지 정한다.
  const left =
    synth && !blocked ? sentences(text).map((part) => part.text) : [];
  const next = () => {
    const sentence = left.shift();
    if (!sentence) return;
    const utterance = new SpeechSynthesisUtterance(sentence);
    utterance.lang = "ko-KR";
    utterance.rate = 1.1;
    utterance.voice = korean(synth.getVoices());
    const startedAt = Date.now();
    utterance.onend = () => {
      // 목소리가 없는 브라우저는 소리 없이 곧바로 끝냈다고 알린다.
      if (sentence.length > 5 && Date.now() - startedAt < 200)
        onTrouble("mute");
      next();
    };
    utterance.onerror = ({ error }) => {
      if (error === "not-allowed") onTrouble("blocked");
    };
    synth.speak(utterance);
  };
  next();
  const giveWay = () => {
    left.length = 0;
  };
  return {
    stop: () => {
      giveWay();
      synth?.cancel();
    },
    yield: giveWay,
    stopAfter: giveWay,
  };
}

/** 사람에 가까운 목소리부터 고른다. */
function korean(voices: SpeechSynthesisVoice[]) {
  const mine = voices.filter(({ lang }) => lang.startsWith("ko"));
  return (
    mine.find(({ name }) => /natural/i.test(name)) ??
    mine.find(({ name }) => /google/i.test(name)) ??
    mine[0] ??
    null
  );
}
