import { useEffect, useRef, useState } from "react";
import type {
  Broadcast,
  BroadcastProduct,
  BroadcastStatus,
  Scene,
} from "../api/broadcasts";
import { elapsed } from "../ui/format";
import { Button } from "../ui/parts";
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
            className="absolute top-2 left-2 max-w-[calc(100%-1rem)] truncate rounded-md bg-white/95 px-2 py-1 text-caption-12 text-gray-900"
          >
            <b>지난 장면 {elapsed(scene.offsetMs)}</b>{" "}
            {broadcast.products.find(({ id }) => id === scene.productId)?.name}
          </p>
          <Button
            tone="overlay"
            className="absolute right-2 bottom-2"
            onClick={onBackToLive}
          >
            지금 방송으로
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
      ) : broadcast.status === "LIVE" ? (
        <ShowCover
          broadcast={broadcast}
          product={product}
          onInspect={onInspect}
        />
      ) : (
        <div className="flex aspect-video flex-col items-center justify-center gap-3 salgu-welcome p-4 text-center text-body-15 font-bold text-fruit-ink">
          <img
            src={storefront}
            alt=""
            className="min-h-0 w-48 object-contain md:w-72"
          />
          <p role="status">{message(broadcast)}</p>
        </div>
      )}
      {!scene && broadcast.playbackUrl && broadcast.status === "LIVE" && (
        <div className="absolute top-3 left-3 md:top-4 md:left-4">
          <LiveStamp startedAt={broadcast.startedAt} />
        </div>
      )}
      {!scene && broadcast.status === "LIVE" && (
        // 아래의 채팅이 밀리지 않게 영상 위에 겹친다.
        <p
          role="status"
          className="absolute inset-x-3 top-12 z-10 rounded-md bg-white/95 px-3 py-2 text-body-14 font-semibold break-keep text-gray-900 empty:hidden md:inset-x-4 md:top-14"
        >
          {sound}
        </p>
      )}
    </section>
  );
}
