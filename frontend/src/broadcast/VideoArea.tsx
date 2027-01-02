import { useEffect, useRef, useState } from "react";
import type {
  Broadcast,
  BroadcastProduct,
  BroadcastStatus,
  Playback,
} from "../api/broadcasts";
import { elapsed } from "../ui/format";
import { PlayIcon } from "../ui/icons";
import { Button } from "../ui/parts";
import { AiHostStage } from "./AiHostStage";
import { LiveStamp, ShowCover } from "./ShowCover";
import storefront from "./salgu.webp";
import type { PlayerLayout } from "./usePlayback";
import { LivePlayer } from "./LivePlayer";
import { LocalViewer } from "./LocalViewer";
import { modelReporter } from "./clicks";
import { aiModelUrl } from "./aiModel";
import { BroadcastModel, StageModel } from "./BroadcastModel";
import type { Live } from "../live/useLive";
import { ViewerCount } from "./ViewerCount";

const MESSAGE: Record<BroadcastStatus, string> = {
  SCHEDULED: "아직 시작하지 않았어요",
  LIVE: "영상 없이 진행 중이에요",
  ENDED: "방송이 끝났어요",
};

function message({ status, endReason }: Broadcast) {
  return endReason === "TIME_LIMIT"
    ? "최대 방송 시간이 지나 방송이 끝났어요"
    : MESSAGE[status];
}

type Props = {
  controls: PlayerLayout;
  broadcast: Broadcast;
  live: Live;
  presenter?: string;
  reconnecting: boolean;
  product?: BroadcastProduct;
  /** 소리가 꺼졌거나 다시 켜졌다는 한 줄. */
  sound: string | null;
  onInspect: (id: number) => void;
  /** 있으면 지금 방송 대신 이 장면을 튼다. */
  scene: Playback | undefined;
  onPlayFull?: () => void;
  onProducts: () => void;
  onBackToLive: () => void;
  onSceneEnd: (scene: Playback) => void;
  /** 지난 장면이 실제로 재생될 때마다. */
  onScenePlay: (scene: Playback) => void;
};

/** 영상 자리. */
export function VideoArea({
  controls,
  broadcast,
  live,
  presenter,
  reconnecting,
  product,
  sound,
  onInspect,
  scene,
  onPlayFull,
  onProducts,
  onBackToLive,
  onSceneEnd,
  onScenePlay,
}: Props) {
  // 지금 방송과 지난 장면을 오가도 소리를 꺼 둔 것이 풀리지 않게 여기서 기억한다.
  const [muted, setMuted] = useState(false);
  const [volume, setVolume] = useState(1);
  const playerControls = { ...controls, volume, setVolume };
  const area = useRef<HTMLElement>(null);
  const liveVideo = useRef<HTMLVideoElement>(null);
  const sceneUrl = scene?.url;
  const url = aiModelUrl(broadcast, product);
  const model = url && product && !scene && !broadcast.playbackUrl && (
    <BroadcastModel
      onReaction={modelReporter(broadcast.id, product.id)}
      key={url}
      url={url}
      name={product.name}
      photo={product.imageUrl}
    />
  );
  useEffect(() => {
    // 휴대폰에서는 상품이 영상 아래에 있어, 누른 뒤 영상이 화면 밖에 있을 수 있다.
    if (sceneUrl) area.current?.scrollIntoView({ block: "start" });
  }, [sceneUrl]);

  return (
    <section ref={area} aria-label="영상" className="relative">
      {scene ? (
        <>
          <LivePlayer
            broadcastId={broadcast.status === "LIVE" ? broadcast.id : undefined}
            controls={playerControls}
            key={scene.url}
            url={scene.url}
            muted={muted}
            onMute={setMuted}
            onEnd={() => onSceneEnd(scene)}
            onPlaying={() => onScenePlay(scene)}
          />
          <p
            role="status"
            className={`scene-stamp pointer-events-none absolute top-2 left-2 truncate rounded-md bg-white/95 px-2 text-caption-12 leading-6 text-gray-900 tabular-nums lg:top-4 lg:left-4 ${reconnecting ? "max-w-[calc(100%-10rem)]" : "max-w-[calc(100%-2rem)]"}`}
          >
            {scene.productId === null ? (
              <b className="font-extrabold">전체 다시보기</b>
            ) : (
              <>
                <b className="mr-2 font-extrabold">
                  지난 장면 {elapsed(scene.offsetMs)}
                </b>
                {
                  broadcast.products.find(({ id }) => id === scene.productId)
                    ?.name
                }
              </>
            )}
          </p>
          <Button
            tone="overlay"
            className="scene-return absolute right-2 top-1 gap-2 rounded-full! px-3! text-body-14! lg:right-4 lg:top-3 lg:px-4!"
            onClick={onBackToLive}
          >
            {broadcast.status === "LIVE" ? (
              <>
                <span className="size-2 rounded-full bg-signal" />
                지금 방송으로
              </>
            ) : (
              "다시보기 닫기"
            )}
          </Button>
        </>
      ) : broadcast.playbackUrl ? (
        <LivePlayer
          broadcastId={broadcast.status === "LIVE" ? broadcast.id : undefined}
          controls={playerControls}
          key={broadcast.playbackUrl}
          ref={liveVideo}
          url={broadcast.playbackUrl}
          muted={muted}
          onMute={setMuted}
        >
          {url && product && (
            <StageModel
              onReaction={modelReporter(broadcast.id, product.id)}
              key={url}
              url={url}
              name={product.name}
              video={liveVideo}
              expandProduct={controls.expandProduct}
            />
          )}
        </LivePlayer>
      ) : broadcast.status === "LIVE" && broadcast.host ? (
        <AiHostStage
          broadcast={broadcast}
          live={live}
          product={product}
          onInspect={onInspect}
          muted={muted}
          onMute={setMuted}
        />
      ) : broadcast.status === "LIVE" ? (
        <LocalViewer
          live={live}
          key={broadcast.id}
          id={broadcast.id}
          startedAt={broadcast.startedAt}
          aiHosted={broadcast.aiHosted}
        >
          <ShowCover
            live={live}
            broadcast={broadcast}
            presenter={presenter}
            product={product}
            onInspect={onInspect}
          >
            {model}
          </ShowCover>
        </LocalViewer>
      ) : (
        <div className="show-cover flex bg-brand-50 w-full items-center justify-center overflow-hidden">
          <div
            className={`flex flex-col items-start gap-[clamp(0.5rem,5cqh,2rem)] pl-[6cqw] ${onPlayFull ? "w-[55%]" : "w-1/2"}`}
          >
            <p
              role={broadcast.status === "ENDED" ? "alert" : "status"}
              className="cover-title font-extrabold text-balance break-keep text-gray-900"
            >
              {message(broadcast)}
            </p>
            {onPlayFull && (
              <Button
                onClick={onPlayFull}
                className="min-w-[min(100%,13rem)] gap-2 px-3! whitespace-nowrap @min-[360px]:min-h-12 @min-[500px]:min-h-14 @min-[500px]:text-title-16!"
              >
                <PlayIcon className="size-5 fill-current" />
                전체 다시보기
              </Button>
            )}
          </div>
          {broadcast.status === "ENDED" && broadcast.products.length > 0 ? (
            <button
              type="button"
              onClick={onProducts}
              className="mr-3 flex min-h-11 min-w-0 flex-1 flex-col items-center gap-2 rounded-xl py-1 text-body-14 font-bold text-brand-900 focus-visible:outline-brand-600"
            >
              <span className="flex -space-x-4" aria-hidden>
                {broadcast.products.slice(0, 3).map((p) => (
                  <img
                    key={p.id}
                    alt=""
                    src={p.imageUrl}
                    className="size-[clamp(2.75rem,13cqw,5rem)] rounded-xl border-2 border-brand-50 object-cover"
                  />
                ))}
              </span>
              <span>상품 {broadcast.products.length}개 보기</span>
            </button>
          ) : (
            <img
              src={storefront}
              alt=""
              className="h-full min-w-0 flex-1 object-contain"
            />
          )}
        </div>
      )}
      {!scene && broadcast.playbackUrl && broadcast.status === "LIVE" && (
        <div className="viewer-live absolute top-2 left-2 flex gap-1 lg:top-4 lg:left-4">
          <LiveStamp startedAt={broadcast.startedAt} />
          <ViewerCount key={live.listening} live={live} />
        </div>
      )}
      {!scene && broadcast.status === "LIVE" && (
        // 아래의 채팅이 밀리지 않게 영상 위에 겹친다.
        <p
          role="status"
          className="absolute inset-x-3 top-12 z-10 rounded-md bg-white/95 px-3 py-2 text-body-14 font-semibold break-keep text-gray-900 empty:hidden md:inset-x-4 md:top-16"
        >
          {sound}
        </p>
      )}

      {reconnecting && (
        <p
          role="status"
          className="viewer-reconnecting absolute top-2 right-2 rounded-md bg-warning-soft px-2 py-1 text-caption-12 font-bold text-warning lg:top-4 lg:right-4"
        >
          다시 연결하는 중이에요
        </p>
      )}
    </section>
  );
}
