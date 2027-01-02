import { lazy, Suspense, useEffect } from "react";
import type { Broadcast, BroadcastProduct } from "../api/broadcasts";
import type { Live } from "../live/useLive";
import { SpeakerIcon, SpeakerMutedIcon } from "../ui/icons";
import { LiveStamp } from "./ShowCover";
import mascot from "./presenter.webp";
import { useHostVoice, useMoment } from "./useHostVoice";
import { useHostViewing } from "./useViewing";

// 진행자를 그리는 코드는 커서, AI 방송을 볼 때만 받는다.
const AiHost = lazy(() =>
  import("./host/AiHost").then(({ AiHost }) => ({ default: AiHost })),
);

type Props = {
  broadcast: Broadcast;
  live: Live;
  product?: BroadcastProduct;
  onInspect: (id: number) => void;
  muted: boolean;
  onMute: (muted: boolean) => void;
};

/** AI가 진행하는 방송의 영상 자리. 진행자는 host/AiHost가 그리고, 자막과 질문과 상품은 여기서 얹는다. */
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
  // 사진은 소개하는 상품이 바뀌었다는 소식이 아니라 귀에 들리는 말을 따라 바뀐다.
  const shown =
    broadcast.products.find(({ id }) => id === said?.line.productId) ?? product;
  const reply = said?.line.replyTo;

  return (
    <div className="show-cover relative isolate flex w-full overflow-hidden bg-brand-50">
      <div className="relative min-w-0 flex-1">
        <Suspense
          fallback={
            <img src={mascot} alt="" className="size-full object-contain" />
          }
        >
          <AiHost voice={voice} />
        </Suspense>
      </div>
      {shown && (
        <button
          type="button"
          aria-label={`${shown.name} 상품 정보`}
          onClick={() => onInspect(shown.id)}
          className="h-full w-[38%] shrink-0 overflow-hidden rounded-l-2xl bg-white focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-gray-900"
        >
          <img
            key={shown.imageUrl}
            src={shown.imageUrl}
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
        <button
          type="button"
          aria-label={muted ? "소리 켜기" : "소리 끄기"}
          onClick={() => onMute(!muted)}
          className="relative flex h-6 items-center gap-1 rounded-md bg-white/95 px-2 text-caption-12 font-bold text-gray-900 after:absolute after:-inset-2.5 focus-visible:outline-2 focus-visible:outline-gray-900 [&_svg]:size-4"
        >
          {muted ? <SpeakerMutedIcon /> : <SpeakerIcon />}
          {muted && "소리 켜기"}
        </button>
      </div>
      {said && (
        <div
          aria-live="off"
          className="pointer-events-none absolute right-2 bottom-2 left-2 grid gap-1.5 @min-[40rem]:right-[40%] @min-[40rem]:bottom-4 @min-[40rem]:left-4"
        >
          {reply && (
            <p className="w-fit max-w-full truncate rounded-lg bg-white/95 px-3 py-1.5 text-caption-13 text-gray-900 @min-[40rem]:text-body-15">
              <b className="mr-1.5 text-brand-600">{reply.nickname}</b>
              {reply.text}
            </p>
          )}
          <p className="w-fit rounded-lg bg-gray-900/85 px-3 py-2 text-body-14 font-bold text-pretty break-keep text-white @min-[40rem]:px-4 @min-[40rem]:py-3 @min-[40rem]:text-heading-20">
            {said.sentence}
          </p>
        </div>
      )}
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
