import { useEffect, useRef, useState } from "react";
import type { Broadcast, BroadcastStatus, Scene } from "../api/broadcasts";
import { Badges, StatusBadge } from "../ui/Badges";
import { elapsed } from "../ui/format";
import { Button, Todo } from "../ui/parts";
import { LivePlayer } from "./LivePlayer";

const MESSAGE: Record<BroadcastStatus, string> = {
  SCHEDULED: "아직 시작하지 않았어요",
  LIVE: "방송 중이에요. 영상은 아직 없어요",
  ENDED: "방송이 끝났어요",
};

function message({ status, endReason }: Broadcast) {
  return endReason === "TIME_LIMIT"
    ? "최대 방송 시간이 지나 방송이 끝났어요"
    : MESSAGE[status];
}

type Props = {
  broadcast: Broadcast;
  /** 있으면 지금 방송 대신 이 장면을 튼다. */
  scene: Scene | undefined;
  onBackToLive: () => void;
  onSceneEnd: (scene: Scene) => void;
};

/** 영상 자리. */
export function VideoArea({
  broadcast,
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
            className="absolute top-3 left-3 max-w-[calc(100%-1.5rem)] truncate rounded-sm bg-gray-900 px-2 py-1 lg:top-4 lg:left-4 text-caption-12"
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
      ) : (
        <p className="flex aspect-video items-center justify-center bg-black p-4 text-center">
          {message(broadcast)}
        </p>
      )}
      {!scene && broadcast.status === "LIVE" && (
        <span className="absolute top-3 left-3 flex lg:top-4 lg:left-4">
          <Badges onAir />
        </span>
      )}
      {broadcast.status === "ENDED" && (
        <span className="absolute top-3 left-3 flex lg:top-4 lg:left-4">
          <StatusBadge status="ENDED" />
        </span>
      )}
      {broadcast.status === "ENDED" && (
        <Todo flow="플로우 3. 위험한 말이 나오면 방송 끝내기">
          끝난 이유 알리기
        </Todo>
      )}
    </section>
  );
}
