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
import { useStocks } from "../broadcast/useStocks";
import { VideoArea } from "../broadcast/VideoArea";
import { useAddToCart } from "../cart/useAddToCart";
import { useLive, useNews } from "../live/useLive";
import { useReadAgain } from "../live/useReadAgain";
import { OrderSheet } from "../order/OrderSheet";
import { useOrder } from "../order/useOrder";
import { fullName, optionName } from "../products/optionChoice";
import { Missing, Notice } from "../ui/parts";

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
  const { data, error, refetch } = useQuery(query);
  useReadAgain(live, query.queryKey);
  const loaded = useStocks(data, live);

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
  const cart = useAddToCart();

  if (!broadcast) {
    if (error?.code === "NOT_FOUND") {
      return <Missing>없는 방송이에요.</Missing>;
    }
    if (error) return <Notice onRetry={refetch}>{error.message}</Notice>;
    return <Notice>불러오는 중</Notice>;
  }
  const isLive = broadcast.status === "LIVE";
  // 보는 중에 끝나면 고르던 사람이 마저 산다(R-504). 언제까지 받을지는 서버가 정한다.
  const canBuy = isLive || ended !== undefined;
  const tab = chosenTab ?? (broadcast.status === "ENDED" ? "products" : "chat");
  return (
    <div className="flex h-full flex-col lg:grid lg:grid-cols-[1fr_360px] lg:gap-4 lg:p-4">
      <div className="shrink-0 lg:-mb-4 lg:grid lg:min-h-0 lg:auto-rows-max lg:grid-cols-1 lg:content-start lg:gap-3 lg:overflow-y-auto lg:pb-4">
        {/* 낮은 노트북이나 눕힌 휴대폰에서 영상이 화면을 다 차지해 상품이 밀려나지 않게, 남는 높이만큼만 넓힌다. */}
        <div className="overflow-hidden bg-black lg:rounded-xl">
          <div className="mx-auto max-w-[calc((100dvh-4.25rem)*16/9)] lg:max-w-[calc((100dvh-16rem)*16/9)]">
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
        <CurrentProductBar
          status={broadcast.status}
          // 설명을 끝냈으면 지금 소개하는 상품이 아니다.
          product={
            isLive && current?.endedMs === null
              ? broadcast.products.find(({ id }) => id === current.productId)
              : undefined
          }
          order={order}
          onOpen={() => setChosenTab("products")}
        />
        <div className="px-4 py-2 lg:px-1 lg:py-0">
          <div className="flex min-h-11 flex-wrap items-center gap-x-3">
            <div className="min-w-0 flex-1">
              <h1 className="truncate text-title-16 font-bold lg:text-heading-24 lg:whitespace-normal lg:wrap-anywhere">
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
      <div className="min-h-64 flex-1 pb-[env(safe-area-inset-bottom)] lg:min-h-0 lg:overflow-hidden lg:rounded-xl lg:border lg:border-dark-line">
        <Tabs
          selected={tab}
          onSelect={setChosenTab}
          tabs={[
            {
              name: "chat",
              label: "채팅",
              children: (
                <ChatArea broadcast={broadcast} notice={notice} live={live} />
              ),
            },
            {
              name: "products",
              label: `상품 ${broadcast.products.length}`,
              children: (
                <ProductArea
                  broadcast={broadcast}
                  current={current}
                  introduced={introduced}
                  scene={scene}
                  onOpenScene={openScene}
                  order={order}
                  cart={cart}
                  canBuy={canBuy}
                />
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
          onAddToCart={(optionId) => {
            const { name, options } = order.sheet!.product;
            const option = options.find(({ id }) => id === optionId)!;
            cart.add(
              { optionId, broadcastId: id },
              fullName({ name, optionName: optionName(option) }),
            );
            order.close();
            // 담은 결과는 상품 칸 아래에 나온다.
            setChosenTab("products");
          }}
          onConfirm={order.confirm}
          onLeave={order.keep}
          onReload={order.reload}
          onClose={order.close}
        />
      )}
    </div>
  );
}
