import { useEffect, useRef } from "react";
import type { Broadcast, BroadcastProduct } from "../api/broadcasts";
import type { HostLine } from "../api/hostLines";
import { useNews, type Live } from "../live/useLive";
import { SpeakerIcon, SpeakerMutedIcon } from "../ui/icons";
import { Button, FOCUS } from "../ui/parts";
import { LiveProduct } from "./LiveProduct";
import { LiveStamp } from "./ShowCover";
import mascot from "./presenter.webp";
import { useHostStage } from "./useHostStage";
import { useHostVoice, useMoment } from "./useHostVoice";
import { useHostViewing } from "./useViewing";

type Props = {
  broadcast: Broadcast;
  live: Live;
  product?: BroadcastProduct;
  onInspect: (id: number) => void;
  muted: boolean;
  onMute: (muted: boolean) => void;
};

/** AI가 진행하는 방송의 영상 자리. 진행자와 상품은 studio/presenterStage가 그리고, 3D는 LiveProduct가 돌린다. */
export function AiHostStage({
  broadcast,
  live,
  product,
  onInspect,
  muted,
  onMute,
}: Props) {
  const { voice, blocked } = useHostVoice(broadcast.host, live);
  const said = useMoment(voice);
  useHostViewing(broadcast.id, blocked === false);
  useEffect(() => voice?.mute(muted), [voice, muted]);
  // 상품은 소개하는 상품이 바뀌었다는 소식이 아니라 귀에 들리는 말을 따라 바뀐다.
  const wanted =
    broadcast.products.find(({ id }) => id === said?.line.productId) ?? product;
  const canvas = useRef<HTMLCanvasElement>(null);
  const { stage, shownId, failed, prepare } = useHostStage(
    canvas,
    broadcast,
    wanted,
    voice,
    said?.sentence ?? "",
  );
  // 말은 들리기 1초쯤 전에 온다. 그 사이에 상품을 그려 둔다.
  useNews<HostLine>(live, "HOST_LINE", ({ productId }) => {
    if (productId !== null) void prepare(productId)?.catch(() => {});
  });
  const shown = broadcast.products.find(({ id }) => id === shownId);
  const reply = said?.line.replyTo;

  return (
    <div className="@container relative isolate bg-brand-900">
      <div className="relative">
        <canvas
          ref={canvas}
          width={1280}
          height={720}
          role="img"
          aria-label="AI 진행자의 방송 화면"
          className="block aspect-video max-h-[calc(var(--viewer-height)-3.25rem)] w-full bg-brand-50 object-contain"
        />
        {!stage && (
          <div className="absolute inset-0 grid place-items-center bg-brand-50">
            <img src={mascot} alt="" className="h-full object-contain" />
            {failed && (
              <p
                role="status"
                className="absolute bottom-4 rounded-lg bg-white/95 px-3 py-2 text-body-14 text-gray-900"
              >
                화면을 그리지 못해 목소리로만 방송해요.
              </p>
            )}
          </div>
        )}
        {/* 자막은 그림 안에 있어 읽어 주는 프로그램에는 따로 적는다. */}
        <p className="sr-only">{said?.sentence}</p>
        {reply && (
          <p className="pointer-events-none absolute top-[11%] left-2 max-w-[38%] truncate rounded-lg bg-white/95 px-2 py-1 text-caption-12 text-gray-900 @min-[40rem]:left-4 @min-[40rem]:px-3 @min-[40rem]:text-body-15">
            <b className="mr-1.5 text-brand-600">{reply.nickname}</b>
            {reply.text}
          </p>
        )}
      </div>
      <div className="flex h-13 items-center justify-between gap-1 px-2 @2xl:gap-3 @2xl:px-4">
        <LiveStamp startedAt={broadcast.startedAt} />
        {stage?.product ? (
          <LiveProduct key={shownId} product={stage.product} />
        ) : (
          shown && (
            <button
              type="button"
              aria-label={`${shown.name} 상품 정보`}
              onClick={() => onInspect(shown.id)}
              className={`absolute top-[12%] right-[3%] bottom-[calc(25%+3.25rem)] w-[55%] cursor-pointer rounded-lg ${FOCUS}`}
            />
          )
        )}
        <Button
          tone="overlay"
          className="min-w-11 shrink-0 gap-2 px-2! whitespace-nowrap @xl:px-3!"
          aria-label={muted ? "소리 켜기" : "소리 끄기"}
          onClick={() => onMute(!muted)}
        >
          {muted ? (
            <SpeakerMutedIcon className="size-5" />
          ) : (
            <SpeakerIcon className="size-5" />
          )}
          <span className={muted ? "" : "hidden @xl:inline"}>
            {muted ? "소리 켜기" : "소리 끄기"}
          </span>
        </Button>
      </div>
      {blocked && (
        // 누름은 문서 전체에서 받는다. 그림이 소리보다 먼저 움직이지 않게 화면을 덮어 둔다.
        <button
          type="button"
          className="absolute inset-0 z-10 grid place-items-center bg-gray-900/60 text-body-16 font-bold text-white focus-visible:outline-2 focus-visible:-outline-offset-4 focus-visible:outline-white"
        >
          <span className="flex items-center gap-2 rounded-full bg-gray-900/85 px-5 py-3">
            <SpeakerIcon />
            눌러서 방송 보기
          </span>
        </button>
      )}
    </div>
  );
}
