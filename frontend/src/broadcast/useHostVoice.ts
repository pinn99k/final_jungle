import { useEffect, useState } from "react";
import type { HostCut, HostLine, HostScene } from "../api/hostLines";
import { type Live, useNews } from "../live/useLive";
import { createHostVoice, type HostVoice, type Moment } from "./hostVoice";

/** 이만큼(ms) 기다려도 소리가 켜지지 않으면 브라우저가 막은 것이다. */
const START_MS = 300;

/** 방송 화면이 열려 있는 동안 AI 진행자의 목소리를 켜 둔다. */
export function useHostVoice(host: HostScene | null, live: Live) {
  const [{ voice, context }, setOpened] = useState<{
    voice: HostVoice | null;
    context: AudioContext | null;
  }>({ voice: null, context: null });
  // 손님이 화면을 한 번도 누르지 않았으면 브라우저가 소리를 막는다. 전화를 받아도 막힌다.
  // 켜 보기 전에는 모른다.
  const [blocked, setBlocked] = useState<boolean>();

  useEffect(() => {
    const opened = new AudioContext();
    const made = createHostVoice(opened);
    const check = () => setBlocked(opened.state !== "running");
    void opened.resume().catch(() => {});
    const timer = window.setTimeout(() => {
      check();
      opened.addEventListener("statechange", check);
    }, START_MS);
    // 닫은 소리는 다시 쓸 수 없다. 개발 모드의 React는 한 번 닫았다 다시 열어서, 열 때마다 새로 만든다.
    // oxlint-disable-next-line react/set-state-in-effect
    setOpened({ voice: made, context: opened });
    return () => {
      window.clearTimeout(timer);
      opened.removeEventListener("statechange", check);
      made.close();
    };
  }, []);

  useEffect(() => {
    if (!blocked || !context) return;
    const open = () => void context.resume().catch(() => {});
    // 어디를 눌러도 켜진다. 손가락으로 누를 때는 떼는 순간부터 소리를 낼 수 있다.
    const pressed = ["click", "keydown"] as const;
    pressed.forEach((type) => document.addEventListener(type, open));
    return () =>
      pressed.forEach((type) => document.removeEventListener(type, open));
  }, [blocked, context]);

  useNews<HostLine>(live, "HOST_LINE", (line) => voice?.say(line));
  useNews<HostCut>(live, "HOST_CUT", (cut) => voice?.cut(cut));
  useNews<{ urls: string[] }>(live, "HOST_SOUNDS", ({ urls }) =>
    voice?.preload(urls),
  );
  // 소식을 듣기 전에 시작한 말은 읽어 온 방송에 있다.
  useEffect(() => {
    if (!voice || !host) return;
    if (host.line) voice.say(host.line);
    voice.preload(host.sounds);
  }, [voice, host]);

  return { voice, blocked };
}

/** 말 끝에 자막이 깜빡이지 않게, 다음 말이 이어지는 동안(ms) 남겨 둔다. */
const LINGER_MS = 800;

/** 자막과 질문에 쓸 만큼만 지금을 다시 읽는다. 문장이 바뀔 때만 화면을 다시 그린다. */
export function useMoment(voice: HostVoice | null) {
  const [shown, setShown] = useState<Pick<Moment, "line" | "sentence">>();
  useEffect(() => {
    if (!voice) return;
    let next = 0;
    let quietSince = 0;
    const look = (time: number) => {
      next = requestAnimationFrame(look);
      const now = voice.now();
      if (now) quietSince = 0;
      else quietSince ||= time;
      setShown((before) => {
        if (!now)
          return before && time - quietSince < LINGER_MS ? before : undefined;
        return before?.line === now.line && before.sentence === now.sentence
          ? before
          : { line: now.line, sentence: now.sentence };
      });
    };
    next = requestAnimationFrame(look);
    return () => cancelAnimationFrame(next);
  }, [voice]);
  return shown;
}
