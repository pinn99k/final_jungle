import { lazy, Suspense, useEffect, useState } from "react";
import type { Broadcast, BroadcastProduct } from "../api/broadcasts";
import type { HostLine } from "../api/hostLines";
import { SpeakerIcon, SpeakerMutedIcon } from "../ui/icons";
import { Button } from "../ui/parts";
import { sentences, speak } from "./hostVoice";
import { LiveStamp } from "./ShowCover";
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
  product?: BroadcastProduct;
  onInspect: (id: number) => void;
  muted: boolean;
  onMute: (muted: boolean) => void;
};

/** AI가 진행하는 방송의 영상 자리. 진행자는 host/AiHost가 그리고, 자막과 질문과 상품은 여기서 얹는다. */
export function AiHostStage({
  broadcast,
  line,
  product,
  onInspect,
  muted,
  onMute,
}: Props) {
  const lineId = line?.id;
  useEffect(() => {
    if (!line || muted) return;
    return speak(line, () => onMute(true));
    // 같은 말을 다시 읽어 와도 처음부터 다시 말하지 않게 번호로만 가린다.
    // oxlint-disable-next-line react-hooks/exhaustive-deps
  }, [lineId, muted]);

  return (
    <div className="show-cover relative isolate flex w-full overflow-hidden bg-cream">
      <div className="relative min-w-0 flex-1">
        <Suspense
          fallback={
            <img src={mascot} alt="" className="size-full object-contain" />
          }
        >
          <AiHost line={line} muted={muted} />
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
      <Button
        tone="overlay"
        className="absolute top-2 right-2 gap-2 px-3! lg:top-4 lg:right-4"
        aria-label={muted ? "소리 켜기" : "소리 끄기"}
        onClick={() => onMute(!muted)}
      >
        {muted ? <SpeakerMutedIcon /> : <SpeakerIcon />}
        {muted && "소리 켜기"}
      </Button>
      {line && (
        <div
          aria-live="off"
          className="pointer-events-none absolute right-2 bottom-2 left-2 grid gap-1.5 @min-[40rem]:right-[40%] @min-[40rem]:bottom-4 @min-[40rem]:left-4"
        >
          {line.replyTo && (
            <p className="w-fit max-w-full truncate rounded-lg bg-white/95 px-3 py-1.5 text-caption-13 text-gray-900 @min-[40rem]:text-body-15">
              <b className="mr-1.5 text-fruit-ink">{line.replyTo.nickname}</b>
              {line.replyTo.text}
            </p>
          )}
          <Caption key={line.id} line={line} />
        </div>
      )}
    </div>
  );
}
