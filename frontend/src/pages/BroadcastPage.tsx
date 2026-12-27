import { useQuery } from "@tanstack/react-query";
import { useRef, useState } from "react";
import { fetchScene, type Broadcast, type Scene } from "../api/broadcasts";
import { broadcastQuery } from "../api/queries";
import { ChatArea } from "../broadcast/ChatArea";
import { ProductArea } from "../broadcast/ProductArea";
import { useCurrentProduct } from "../broadcast/useCurrentProduct";
import { VideoArea } from "../broadcast/VideoArea";
import { useLive, useNews } from "../live/useLive";
import { useReadAgain } from "../live/useReadAgain";
import { Notice, PageTitle } from "../ui/parts";

/** 읽은 뒤에 온 소식을 읽은 것 위에 덮는다. 소식보다 늦게 읽었으면 읽은 것이 맞다. */
function latest(
  loaded: Broadcast,
  started: Pick<Broadcast, "startedAt" | "playbackUrl"> | undefined,
  ended: Pick<Broadcast, "endReason"> | undefined,
): Broadcast {
  if (ended || loaded.status === "ENDED") {
    return {
      ...loaded,
      status: "ENDED",
      endReason: ended?.endReason ?? loaded.endReason,
      endsAt: null,
      playbackUrl: null,
    };
  }
  if (!started || loaded.playbackUrl) return loaded;
  return { ...loaded, ...started, status: "LIVE" };
}

/** 방송 화면. 여러 플로우가 함께 만들므로 영상, 상품, 채팅을 서로 다른 파일로 나눴다. */
export function BroadcastPage({ id }: { id: number }) {
  const live = useLive(id);
  const query = broadcastQuery(id);
  const { data: loaded, error, refetch } = useQuery(query);
  useReadAgain(live, query.queryKey);

  // 기다리던 모두가 한꺼번에 다시 읽지 않게 소식에 담긴 것만 바꾼다.
  const [started, setStarted] =
    useState<Pick<Broadcast, "startedAt" | "playbackUrl">>();
  useNews(live, "BROADCAST_STARTED", setStarted);
  // 끝난 방송은 다시 켜지지 않는다. 모두가 한꺼번에 다시 읽지 않게 소식만으로 바꾼다.
  const [ended, setEnded] = useState<Pick<Broadcast, "endReason">>();
  useNews(live, "BROADCAST_ENDED", setEnded);
  const { current, introduced } = useCurrentProduct(loaded, live);
  const [scene, setScene] = useState<Scene>();
  // 장면을 여는 요청이 늦게 돌아와도 마지막에 누른 버튼이 우선한다.
  const sceneRequest = useRef(0);
  const openScene = async (productId: number) => {
    const request = ++sceneRequest.current;
    try {
      const next = await fetchScene(id, productId);
      if (request === sceneRequest.current) setScene(next);
    } catch (error) {
      if (request === sceneRequest.current) throw error;
    }
  };
  const backToLive = () => {
    sceneRequest.current++;
    setScene(undefined);
  };
  const broadcast = loaded && latest(loaded, started, ended);

  if (!broadcast) {
    if (error?.code === "NOT_FOUND") return <Notice>없는 방송이에요.</Notice>;
    if (error) return <Notice onRetry={refetch}>{error.message}</Notice>;
    return <Notice>불러오는 중</Notice>;
  }
  return (
    <>
      <PageTitle>{broadcast.title}</PageTitle>
      {live.connection === "lost" && (
        <p role="status" className="mb-3 text-sm text-amber-700">
          다시 연결하는 중이에요
        </p>
      )}
      <div className="grid gap-4 md:grid-cols-2">
        <VideoArea
          broadcast={broadcast}
          // 끝난 방송에서는 끝났다는 안내가 먼저다.
          scene={broadcast.status === "LIVE" ? scene : undefined}
          onBackToLive={backToLive}
          onSceneEnd={(finished) =>
            setScene((current) => (current === finished ? undefined : current))
          }
        />
        <div>
          <ProductArea
            broadcast={broadcast}
            current={current}
            introduced={introduced}
            scene={scene}
            onOpenScene={openScene}
          />
          <ChatArea broadcast={broadcast} live={live} />
        </div>
      </div>
    </>
  );
}
