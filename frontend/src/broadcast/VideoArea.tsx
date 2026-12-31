import { useEffect, useRef, useState } from "react";
import type {
  Broadcast,
  BroadcastProduct,
  BroadcastStatus,
  Scene,
} from "../api/broadcasts";
import { elapsed } from "../ui/format";
import { Button } from "../ui/parts";
import type { Live } from "../live/useLive";
import { AiHostStage } from "./AiHostStage";
import { LiveStamp, ShowCover } from "./ShowCover";
import storefront from "./salgu.webp";
import { LivePlayer } from "./LivePlayer";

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
  broadcast: Broadcast;
  live: Live;
  presenter?: string;
  reconnecting: boolean;
  product?: BroadcastProduct;
  /** 소리가 꺼졌거나 다시 켜졌다는 한 줄. */
  sound: string | null;
  onInspect: (id: number) => void;
  /** 있으면 지금 방송 대신 이 장면을 튼다. */
  scene: Scene | undefined;
  onBackToLive: () => void;
  onSceneEnd: (scene: Scene) => void;
};

/** 영상 자리. */
export function VideoArea({
  broadcast,
  live,
  presenter,
  reconnecting,
  product,
  sound,
  onInspect,
  scene,
  onBackToLive,
  onSceneEnd,
}: Props) {
  // 지금 방송과 지난 장면을 오가도 소리를 꺼 둔 것이 풀리지 않게 여기서 기억한다.
  const [muted, setMuted] = useState(false);
  const area = useRef<HTMLElement>(null);
  const sceneUrl = scene?.url;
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
            key={scene.url}
            url={scene.url}
            muted={muted}
            onMute={setMuted}
            onEnd={() => onSceneEnd(scene)}
          />
          <p
            role="status"
            className={`absolute top-2 left-2 truncate rounded-md bg-white/95 px-2 text-caption-12 leading-6 text-gray-900 tabular-nums lg:top-4 lg:left-4 ${reconnecting ? "max-w-[calc(100%-10rem)]" : "max-w-[calc(100%-2rem)]"}`}
          >
            <b className="mr-2 font-extrabold">
              지난 장면 {elapsed(scene.offsetMs)}
            </b>
            {broadcast.products.find(({ id }) => id === scene.productId)?.name}
          </p>
          <Button
            tone="overlay"
            className="absolute right-2 bottom-2 gap-2 rounded-full! px-3! text-body-14! lg:right-4 lg:bottom-4 lg:px-4!"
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
          key={broadcast.playbackUrl}
          url={broadcast.playbackUrl}
          muted={muted}
          onMute={setMuted}
        />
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
        <ShowCover
          broadcast={broadcast}
          presenter={presenter}
          product={product}
          onInspect={onInspect}
        />
      ) : (
        <div className="show-cover flex bg-brand-50 w-full items-center justify-center overflow-hidden">
          <p
            role={broadcast.status === "ENDED" ? "alert" : "status"}
            className="cover-title w-1/2 pl-[6cqw] font-extrabold text-balance break-keep text-gray-900"
          >
            {message(broadcast)}
          </p>
          <img
            src={storefront}
            alt=""
            className="h-full w-1/2 object-contain"
          />
        </div>
      )}
      {!scene && broadcast.playbackUrl && broadcast.status === "LIVE" && (
        <div className="viewer-live absolute top-2 left-2 flex lg:top-4 lg:left-4">
          <LiveStamp startedAt={broadcast.startedAt} />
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
