import { useEffect, useRef, useState } from "react";
import type { HostLine } from "../api/hostLines";
import { SpeakerIcon, SpeakerMutedIcon } from "../ui/icons";
import { Button } from "../ui/parts";
import {
  loadVoices,
  sentences,
  speak,
  unlock,
  type Speaking,
} from "./hostVoice";
import type { Noticed } from "./useHostLine";

/** 지금 말하는 문장 하나만 자막으로 보인다. */
function Caption({ line }: { line: HostLine }) {
  const parts = sentences(line.text);
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 200);
    return () => window.clearInterval(timer);
  }, []);
  const played = (now - line.startedAt) / line.durationMs;
  const current = parts.findLast(({ from }) => from <= played) ?? parts[0];
  return (
    <p className="w-fit rounded-lg bg-gray-900/85 px-3 py-2 text-body-14 font-bold text-pretty break-keep text-white @min-[40rem]:px-4 @min-[40rem]:py-3 @min-[40rem]:text-heading-20">
      {current?.text}
    </p>
  );
}

type Props = {
  line: HostLine | null;
  noticed: Noticed | null;
  muted: boolean;
  onMute: (muted: boolean) => void;
};

/**
 * AI 진행자의 목소리와 자막. 진행자나 상품을 어떻게 보일지는 모른다. 어떤 화면이든 relative인 칸 안에 놓으면 그 위에
 * 얹힌다.
 */
export function HostVoice({ line, noticed, muted, onMute }: Props) {
  // 손님이 끈 것(muted)과 브라우저가 막은 것(blocked)은 다르다. 막힌 소리는 어디든 한 번 누르면 켠다.
  const [blocked, setBlocked] = useState(false);
  const [mute, setMute] = useState(false);
  const speaking = useRef<Speaking>(undefined);
  const lineId = line?.id;
  useEffect(() => {
    if (!line || muted || blocked) return;
    speaking.current = speak(line, (trouble) =>
      trouble === "blocked" ? setBlocked(true) : setMute(trouble === "mute"),
    );
    return () => speaking.current?.yield();
    // 같은 말을 다시 읽어 와도 처음부터 다시 말하지 않게 번호로만 가린다.
    // oxlint-disable-next-line react-hooks/exhaustive-deps
  }, [lineId, muted, blocked]);
  useEffect(() => {
    if (muted || blocked) speaking.current?.stop();
  }, [muted, blocked]);
  useEffect(() => {
    loadVoices();
    return () => speaking.current?.stop();
  }, []);
  useEffect(() => {
    if (noticed?.lineId === lineId && noticed?.stopAfterMs != null)
      speaking.current?.stopAfter(noticed.stopAfterMs);
    // oxlint-disable-next-line react-hooks/exhaustive-deps
  }, [noticed]);
  useEffect(() => {
    if (!blocked) return;
    const open = () => {
      unlock();
      setBlocked(false);
    };
    // 채팅을 쓰거나 다른 곳을 눌러도 켜진다. 손가락으로 누를 때는 떼는 순간부터 소리를 낼 수 있다.
    const pressed = ["click", "keydown"] as const;
    pressed.forEach((type) => document.addEventListener(type, open));
    return () =>
      pressed.forEach((type) => document.removeEventListener(type, open));
  }, [blocked]);
  const silent = muted || blocked;

  return (
    <div className="@container pointer-events-none absolute inset-0">
      {noticed && (
        <p className="absolute top-11 left-2 flex max-w-[58%] items-center gap-1.5 rounded-lg bg-white/95 px-3 py-1.5 text-caption-13 text-gray-900 lg:top-18 lg:left-[4.5%] lg:max-w-[38%] @min-[40rem]:text-body-15">
          <b className="shrink-0 text-brand-600">{noticed.nickname}</b>
          <span className="truncate">{noticed.text}</span>
          <span className="shrink-0 font-bold">곧 답할게요</span>
        </p>
      )}
      <Button
        tone="overlay"
        className="pointer-events-auto absolute top-2 right-2 gap-2 px-3! lg:top-4 lg:right-4"
        aria-label={silent ? "소리 켜기" : "소리 끄기"}
        // 막힌 소리는 이 누름을 받은 문서가 켠다.
        onClick={() => !blocked && onMute(!muted)}
      >
        {silent ? <SpeakerMutedIcon /> : <SpeakerIcon />}
        {silent && "소리 켜기"}
      </Button>
      {mute && !silent && line && !line.audioUrl && (
        <p
          role="status"
          className="absolute top-14 right-2 rounded-lg bg-gray-900/85 px-3 py-1.5 text-caption-13 text-white lg:top-18 lg:right-4"
        >
          이 브라우저에서는 지금 목소리가 안 나와요. 크롬에서 열면 들려요.
        </p>
      )}
      {line && (
        <div
          aria-live="off"
          className="absolute right-2 bottom-2 left-2 grid gap-1.5 @min-[40rem]:right-[58%] @min-[40rem]:bottom-[5%] @min-[40rem]:left-[4.5%]"
        >
          {line.replyTo && (
            <p className="w-fit max-w-full truncate rounded-lg bg-white/95 px-3 py-1.5 text-caption-13 text-gray-900 @min-[40rem]:text-body-15">
              <b className="mr-1.5 text-brand-600">{line.replyTo.nickname}</b>
              {line.replyTo.text}
            </p>
          )}
          <Caption key={line.id} line={line} />
        </div>
      )}
    </div>
  );
}
