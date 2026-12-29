import { lazy, Suspense, useEffect, useRef, useState } from "react";
import type { Broadcast, BroadcastProduct } from "../api/broadcasts";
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
import { LiveStamp } from "./ShowCover";
import type { Noticed } from "./useHostLine";
import mascot from "./presenter.webp";

// 진행자를 그리는 코드는 커서, AI 방송을 볼 때만 받는다.
const AiHost = lazy(() =>
  import("./host/AiHost").then(({ AiHost }) => ({ default: AiHost })),
);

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
  broadcast: Broadcast;
  line: HostLine | null;
  noticed: Noticed | null;
  product?: BroadcastProduct;
  onInspect: (id: number) => void;
  muted: boolean;
  onMute: (muted: boolean) => void;
};

/** AI가 진행하는 방송의 영상 자리. 진행자는 host/AiHost가 그리고, 자막과 질문과 상품은 여기서 얹는다. */
export function AiHostStage({
  broadcast,
  line,
  noticed,
  product,
  onInspect,
  muted,
  onMute,
}: Props) {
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
    <div className="show-cover relative isolate flex w-full overflow-hidden bg-brand-50">
      <div className="relative min-w-0 flex-1">
        <Suspense
          fallback={
            <img src={mascot} alt="" className="size-full object-contain" />
          }
        >
          <AiHost
            line={line}
            muted={silent}
            noticedAt={noticed?.noticedAt ?? null}
          />
        </Suspense>
      </div>
      {product && (
        <button
          type="button"
          aria-label={`${product.name} 상품 정보`}
          onClick={() => onInspect(product.id)}
          className="h-full w-[38%] shrink-0 overflow-hidden rounded-l-2xl bg-white focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-gray-900"
        >
          <img
            key={product.imageUrl}
            src={product.imageUrl}
            alt=""
            className="size-full object-cover object-top"
          />
        </button>
      )}
      <div className="absolute top-2 left-2 flex items-center gap-1.5 lg:top-4 lg:left-4">
        <LiveStamp startedAt={broadcast.startedAt} />
        <span className="rounded-md bg-white/95 px-2 py-1 text-caption-12 font-bold text-gray-900">
          AI 진행자
        </span>
      </div>
      {/* 자막 곁에 두면 자막이 밀려 진행자의 입을 가린다. */}
      {noticed && (
        <p className="absolute top-11 left-2 flex max-w-[58%] items-center gap-1.5 rounded-lg bg-white/95 px-3 py-1.5 text-caption-13 text-gray-900 lg:top-14 lg:left-4 @min-[40rem]:text-body-15">
          <b className="shrink-0 text-brand-600">{noticed.nickname}</b>
          <span className="truncate">{noticed.text}</span>
          <span className="shrink-0 font-bold">곧 답할게요</span>
        </p>
      )}
      <Button
        tone="overlay"
        className="absolute top-2 right-2 gap-2 px-3! lg:top-4 lg:right-4"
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
      {blocked && !muted && (
        <Button
          tone="overlay"
          className="absolute top-1/2 left-[31%] -translate-1/2 gap-2 px-5! py-3! text-body-16 font-bold shadow-lg"
        >
          <SpeakerIcon />
          소리 켜고 보기
        </Button>
      )}
      {line && (
        <div
          aria-live="off"
          className="pointer-events-none absolute right-2 bottom-2 left-2 grid gap-1.5 @min-[40rem]:right-[40%] @min-[40rem]:bottom-4 @min-[40rem]:left-4"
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
