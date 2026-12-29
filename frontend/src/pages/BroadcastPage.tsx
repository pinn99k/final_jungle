import { useQuery } from "@tanstack/react-query";
import { useRef, useState } from "react";
import { fetchScene, type Broadcast, type Scene } from "../api/broadcasts";
import { broadcastQuery } from "../api/queries";
import { ChatArea } from "../broadcast/ChatArea";
import { CurrentProductBar } from "../broadcast/CurrentProductBar";
import { LikeButton } from "../broadcast/LikeButton";
import { ProductArea } from "../broadcast/ProductArea";
import { Tabs } from "../broadcast/Tabs";
import { useCurrentProduct } from "../broadcast/useCurrentProduct";
import { useNotice } from "../broadcast/useNotice";
import { VideoArea } from "../broadcast/VideoArea";
import { useLive, useNews } from "../live/useLive";
import { useReadAgain } from "../live/useReadAgain";
import { OrderSheet } from "../order/OrderSheet";
import { useOrder } from "../order/useOrder";
import { Missing, Notice, Skeleton } from "../ui/parts";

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
  const notice = useNotice(loaded, live);
  const [scene, setScene] = useState<Scene>();
  // 고르기 전에는 방송 상태에 맞는 칸을 보여 준다. 끝나면 이 방송의 상품이 먼저다.
  const [chosenTab, setChosenTab] = useState<"chat" | "products">();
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
  const order = useOrder(id, loaded?.products, error !== null);

  if (!broadcast) {
    if (error?.code === "NOT_FOUND") {
      return <Missing>없는 방송이에요.</Missing>;
    }
    if (error) return <Notice onRetry={refetch}>{error.message}</Notice>;
    return <Loading />;
  }
  const isLive = broadcast.status === "LIVE";
  // 보는 중에 끝나면 고르던 사람이 마저 산다(R-504). 언제까지 받을지는 서버가 정한다.
  const canBuy = isLive || ended !== undefined;
  const tab = chosenTab ?? (broadcast.status === "ENDED" ? "products" : "chat");
  const bar = {
    status: broadcast.status,
    // 설명을 끝냈으면 지금 소개하는 상품이 아니다.
    product:
      isLive && current?.endedMs === null
        ? broadcast.products.find(({ id }) => id === current.productId)
        : undefined,
    order,
    onOpen: () => setChosenTab("products"),
  };
  return (
    <div className="flex h-full flex-col lg:grid lg:grid-cols-[1fr_360px]">
      <div className="shrink-0 lg:min-h-0 lg:overflow-y-auto lg:p-5">
        {/* 낮은 노트북이나 눕힌 휴대폰에서 영상이 화면을 다 차지해 상품이 밀려나지 않게, 남는 높이만큼만 넓힌다. */}
        <div className="overflow-hidden bg-black lg:rounded-xl">
          <div className="mx-auto max-w-[calc((100dvh-4.25rem)*16/9)] lg:max-w-[calc((100dvh-17.5rem)*16/9)]">
            <VideoArea
              broadcast={broadcast}
              // 끝난 방송에서는 끝났다는 안내가 먼저다.
              scene={isLive ? scene : undefined}
              onBackToLive={backToLive}
              onSceneEnd={(finished) =>
                setScene((current) =>
                  current === finished ? undefined : current,
                )
              }
            />
          </div>
        </div>
        <CurrentProductBar {...bar} className="max-lg:hidden" />
        <div className="px-4 py-2 lg:px-0 lg:py-4">
          <div className="flex min-h-11 flex-wrap items-center gap-x-3">
            <div className="min-w-0 flex-1">
              <h1 className="truncate text-title-16 font-bold lg:text-heading-20 lg:whitespace-normal lg:wrap-anywhere">
                {broadcast.title}
              </h1>
              {/* 끊겼다는 말도 같은 줄에 적어 아래의 채팅이 밀리지 않게 한다. */}
              {live.connection === "lost" ? (
                <p
                  role="status"
                  className="truncate text-caption-13 text-dark-warning"
                >
                  다시 연결하는 중이에요
                </p>
              ) : (
                <p className="truncate text-caption-13 text-dark-muted">
                  {broadcast.companyNickname}
                </p>
              )}
            </div>
            {broadcast.status !== "SCHEDULED" && (
              <LikeButton broadcastId={id} open={isLive} live={live} />
            )}
          </div>
        </div>
      </div>
      <div className="min-h-84 flex-1 pb-[env(safe-area-inset-bottom)] lg:min-h-0 lg:border-l lg:border-dark-line lg:bg-dark-panel">
        <Tabs
          selected={tab}
          onSelect={setChosenTab}
          tabs={[
            {
              name: "chat",
              label: "채팅",
              children: (
                <ChatArea
                  broadcast={broadcast}
                  notice={notice}
                  live={live}
                  aboveForm={
                    <CurrentProductBar {...bar} className="lg:hidden" />
                  }
                />
              ),
            },
            {
              name: "products",
              label: `상품 ${broadcast.products.length}`,
              children: (
                <div className="flex min-h-full flex-col">
                  <div className="flex-1">
                    <ProductArea
                      broadcast={broadcast}
                      current={current}
                      introduced={introduced}
                      scene={scene}
                      onOpenScene={openScene}
                      order={order}
                      canBuy={canBuy}
                    />
                  </div>
                  <CurrentProductBar
                    {...bar}
                    className="sticky bottom-0 lg:hidden"
                  />
                </div>
              ),
            },
          ]}
        />
      </div>
      {order.sheet && (
        <OrderSheet
          {...order.sheet}
          seller={broadcast.companyNickname}
          onChoose={order.choose}
          onConfirm={order.confirm}
          onLeave={order.keep}
          onReload={order.reload}
          onClose={order.close}
        />
      )}
    </div>
  );
}

/** 영상과 상품, 채팅이 들어올 자리를 먼저 잡는다. */
function Loading() {
  return (
    <div
      role="status"
      className="flex h-full flex-col lg:grid lg:grid-cols-[1fr_360px]"
    >
      <span className="sr-only">방송을 불러오는 중</span>
      <div className="lg:p-5">
        <div className="mx-auto max-w-[calc((100dvh-4.25rem)*16/9)] lg:max-w-[calc((100dvh-17.5rem)*16/9)]">
          <Skeleton className="aspect-video max-lg:rounded-none" />
        </div>
        <div className="grid gap-2 p-4 lg:px-0">
          <Skeleton className="h-5 w-2/3" />
          <Skeleton className="h-4 w-1/4" />
        </div>
      </div>
      <div className="flex-1 lg:border-l lg:border-dark-line lg:bg-dark-panel" />
    </div>
  );
}
