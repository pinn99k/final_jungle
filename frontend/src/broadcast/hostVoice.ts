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

/** 한마디를 소리로 낸다. 돌려준 함수를 부르면 멈춘다. 브라우저가 막으면 onBlocked를 부른다. */
export function speak(line: HostLine, onBlocked: () => void) {
  const late = Math.max(0, Date.now() - line.startedAt);
  if (line.audioUrl) {
    const audio = new Audio(line.audioUrl);
    audio.currentTime = late > 300 ? late / 1000 : 0;
    audio.play().catch((error: Error) => {
      if (error.name === "NotAllowedError") onBlocked();
      // 다음 말로 넘어가며 멈춘 것은 잘못이 아니다.
      else if (error.name !== "AbortError")
        console.warn("진행자의 소리를 틀지 못함:", error.name);
    });
    return () => audio.pause();
  }
  // 미리 만든 소리가 없는 말은 브라우저의 한국어 목소리로 읽는다. 없는 기기에서는 자막만 나온다.
  const synth = window.speechSynthesis;
  if (!synth) return () => {};
  // 소리를 켠 적이 없으면 크롬은 막고, 막았다고 알리지 않을 때가 있다.
  if (navigator.userActivation && !navigator.userActivation.hasBeenActive) {
    onBlocked();
    return () => {};
  }
  const words = rest(line.text, late / line.durationMs);
  if (!words) return () => {};
  const utterance = new SpeechSynthesisUtterance(words);
  utterance.lang = "ko-KR";
  utterance.rate = 1.1;
  utterance.voice =
    synth.getVoices().find(({ lang }) => lang.startsWith("ko")) ?? null;
  utterance.onerror = ({ error }) => {
    if (error === "not-allowed") onBlocked();
  };
  synth.speak(utterance);
  return () => synth.cancel();
}
