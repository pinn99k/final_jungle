import { usePageTitle } from "../app/usePageTitle";
import { useQuery } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import { fetchScene, type Broadcast, type Playback } from "../api/broadcasts";
import {
  aiAvailabilityQuery,
  broadcastQuery,
  productQaQuery,
  timelineQuery,
} from "../api/queries";
import { useMember } from "../auth/member";
import { ChatOverlayControls } from "../broadcast/ChatOverlayControls";
import { useChatOverlay } from "../broadcast/useChatOverlay";
import { NoticeBar } from "../broadcast/NoticeBar";
import { ChatArea } from "../broadcast/ChatArea";
import { aiModelUrl } from "../broadcast/aiModel";
import { CurrentProductBar } from "../broadcast/CurrentProductBar";
import { LiveTimeline } from "../broadcast/LiveTimeline";
import { LikeButton } from "../broadcast/LikeButton";
import { ProfileLinks } from "../broadcast/ProfileLinks";
import { MoreProducts } from "../broadcast/MoreProducts";
import { ProductQa, type QuestionProduct } from "../products/ProductQa";
import { ProductSheet } from "../broadcast/ProductSheet";
import { ProductArea } from "../broadcast/ProductArea";
import { Tabs } from "../broadcast/Tabs";
import { sendProductClick, sendSceneView } from "../broadcast/clicks";
import { useCurrentProduct } from "../broadcast/useCurrentProduct";
import { useNotice } from "../broadcast/useNotice";
import { useSound } from "../broadcast/useSound";
import { useStocks } from "../broadcast/useStocks";
import { useFullscreen } from "../broadcast/useFullscreen";
import type { ViewerTab } from "../broadcast/usePlayback";
import { VideoArea } from "../broadcast/VideoArea";
import { useLive, useNews } from "../live/useLive";
import { useReadAgain } from "../live/useReadAgain";
import { OrderSheet } from "../order/OrderSheet";
import { useOrder } from "../order/useOrder";
import { PayDeadline } from "../payment/PayDeadline";
import { ChatIcon, ChaptersIcon, TestIcon } from "../broadcast/BroadcastIcons";
import { TestPanel } from "../broadcast/TestPanel";
import { ProductsIcon } from "../ui/icons";
import { Missing, Notice } from "../ui/parts";

const SCREEN = "broadcast-viewer mx-auto grid h-full";
const STAGE =
  "viewer-stage @container/stage grid min-h-0 min-w-0 auto-rows-max grid-cols-1 content-start overflow-y-auto lg:gap-3";
const PANEL =
  "viewer-panel min-w-0 overflow-hidden border-gray-200 bg-white pb-[env(safe-area-inset-bottom)]";

function Loading() {
  return (
    <div className={SCREEN} role="status">
      <div className={STAGE}>
        <div className="big-screen flex aspect-video max-h-(--viewer-height) w-full items-center justify-center gap-3 bg-gray-900 text-body-15 font-semibold text-white lg:rounded-xl">
          <span className="size-5 rounded-full border-2 border-white/30 border-t-white motion-safe:animate-spin" />
          방송을 불러오고 있어요
        </div>
        <div className="flex h-20 items-center gap-3 px-4" aria-hidden>
          <div className="size-14 rounded-lg bg-gray-100" />
          <div className="grid flex-1 gap-2">
            <div className="h-4 w-1/2 max-w-72 rounded bg-gray-100" />
            <div className="h-4 w-1/3 max-w-32 rounded bg-gray-100" />
          </div>
        </div>
        <div className="h-14 lg:h-16" />
      </div>
      <div className={PANEL} aria-hidden>
        <div className="h-12 border-b border-gray-200 bg-gray-50" />
      </div>
    </div>
  );
}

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

/**
 * 방송 화면. 여러 플로우가 함께 만들므로 영상, 상품, 채팅을 서로 다른 파일로 나눴다.
 *
 * @param trialId 시험 시나리오 화면이 켠 시험의 번호. 시험 칸을 먼저 열고 구매는 막는다
 */
export function BroadcastPage({
  id,
  trialId,
}: {
  id: number;
  trialId?: number;
}) {
  const live = useLive(id);
  const query = broadcastQuery(id);
  const { data, error, refetch } = useQuery(query);
  useReadAgain(live, query.queryKey);
  const loaded = useStocks(data, live);
  // 소식에 담긴 것으로 먼저 바꾼다.
  const [started, setStarted] =
    useState<Pick<Broadcast, "startedAt" | "playbackUrl">>();
  useNews(live, "BROADCAST_STARTED", setStarted);
  // 기다리는 사이 기업이 바꾼 가격과 재고(R-822)는 모두가 한꺼번에 읽지 않게 3초 안에 흩어서 읽는다.
  useEffect(() => {
    if (!started) return;
    const timer = setTimeout(refetch, Math.random() * 3_000);
    return () => clearTimeout(timer);
  }, [started, refetch]);
  // 끝난 방송은 다시 켜지지 않는다. 모두가 한꺼번에 다시 읽지 않게 소식만으로 바꾼다.
  const [ended, setEnded] = useState<Pick<Broadcast, "endReason">>();
  useNews(live, "BROADCAST_ENDED", setEnded);
  // 끊긴 사이에 끝나면 종료 소식 없이 ENDED를 읽는다. 구매와 누름 기록을 위해 이 화면에서 방송 중인 것을 봤는지 기억한다.
  // 보관해 둔 옛 LIVE 답은 본 것이 아니라서, 화면을 연 뒤에 물은 답만 친다. 시계가 거칠면 두 때가 같을 수 있다.
  const [openedAt] = useState(() => performance.now());
  const [seenLive, setSeenLive] = useState(false);
  const readLive = data?.status === "LIVE" && data.askedAt >= openedAt;
  if (!seenLive && (started || readLive)) setSeenLive(true);
  const { current, introduced } = useCurrentProduct(loaded, live);
  const notice = useNotice(loaded, live);
  const sound = useSound(loaded, live);
  // 방송에서 다른 상품을 소개해도 손님이 열어 둔 상품은 바꾸지 않는다.
  const [inspectedId, inspect] = useState<number>();
  const qa = useQuery(productQaQuery);
  const [asking, ask] = useState<QuestionProduct>();
  const broadcast = loaded && latest(loaded, started, ended);
  usePageTitle(
    broadcast
      ? (broadcast.status === "LIVE"
          ? "🔴 LIVE · "
          : broadcast.status === "ENDED"
            ? "종료 · "
            : "방송 전 · ") + broadcast.title
      : "방송 시청",
  );
  const lastPosition = useRef(0);
  const [selection, setScene] = useState<{
    scene: Playback;
    status: Broadcast["status"];
    resume?: number;
    previous?: { scene: Playback; position: number };
  }>();
  // 채팅을 보고 있어도 끝나는 순간에는 상품을 먼저 연다. 그 뒤에는 다시 고를 수 있다.
  const member = useMember();
  const mine = !!broadcast?.aiHosted && member?.id === broadcast.companyId;
  const availability = useQuery({ ...aiAvailabilityQuery, enabled: mine });
  const testing =
    trialId !== undefined || (mine && !!availability.data?.testing);
  const activeTab = useState<ViewerTab>(trialId ? "test" : "chat");
  const endedTab = useState<ViewerTab>(trialId ? "test" : "products");
  const chat = useChatOverlay("(min-width: 56rem) and (min-height: 34rem)");
  const [chatRoot, setChatRoot] = useState<HTMLDivElement | null>(null);
  // 장면을 여는 요청이 늦게 돌아와도 마지막에 누른 버튼이 우선한다.
  const sceneRequest = useRef(0);
  const openScene = async (productId: number, atMs?: number) => {
    const request = ++sceneRequest.current;
    try {
      const next = await fetchScene(id, productId, atMs);
      if (request === sceneRequest.current && broadcast)
        setScene({
          scene: next,
          status: broadcast.status,
          previous:
            playback && playback.url !== next.url
              ? { scene: playback, position: lastPosition.current }
              : undefined,
        });
    } catch (error) {
      if (request === sceneRequest.current) throw error;
    }
  };
  const backToLive = () => {
    sceneRequest.current++;
    setScene(undefined);
  };
  const order = useOrder(id, loaded?.products, error !== null);

  const [tab, setChosenTab] =
    broadcast?.status === "ENDED" ? endedTab : activeTab;
  const canReplay =
    !!broadcast &&
    broadcast.status !== "SCHEDULED" &&
    (broadcast.status === "LIVE" ||
      broadcast.endReason === "HOST" ||
      broadcast.endReason === "TIME_LIMIT") &&
    broadcast.recorded &&
    (broadcast.status === "ENDED" || broadcast.products.length > 0);
  const timelineVisible =
    canReplay && (tab === "timeline" || broadcast?.status === "ENDED");
  const timeline = useQuery({
    ...timelineQuery(id, broadcast?.status ?? "SCHEDULED"),
    enabled: timelineVisible,
    refetchOnWindowFocus: broadcast?.status === "ENDED",
    refetchInterval: timelineVisible ? 15000 : false,
    gcTime: 0,
  });
  const archive = canReplay && broadcast.status === "ENDED";
  const fullReplay =
    archive && timeline.data?.availability === "READY"
      ? timeline.data.replay
      : null;
  const hasTimeline = canReplay && (!archive || !!timeline.data?.marks.length);
  const selected =
    tab === "timeline" && !hasTimeline
      ? "products"
      : tab === "test" && !testing
        ? "chat"
        : tab;
  // 다른 창에서 다시보기를 지운 뒤 목차가 갱신되면 재생 중인 장면도 내린다.
  const playback =
    canReplay &&
    selection?.status === broadcast?.status &&
    (broadcast?.status === "LIVE" || timeline.data?.availability !== "NONE")
      ? selection?.scene
      : undefined;
  const scene = playback?.productId === null ? undefined : playback;
  const hasVideo = !!playback || !!broadcast?.playbackUrl;
  // PC 결제창과 마감 안내는 방송 요소 바깥에 떠서 전체 화면에 가려진다.
  const screen = useFullscreen(hasVideo && !order.payUntil);
  const [wide, setWide] = useState(false);
  const [panel, setPanel] = useState(false);
  const theater = wide && chat.wide && hasVideo && !screen.full;
  const selectPanel = (next?: ViewerTab) => {
    if (next) setChosenTab(next);
    setPanel(!!next);
  };
  if (!broadcast) {
    if (!error) return <Loading />;
    return (
      <div className="grid min-h-full place-items-center">
        {error.code === "NOT_FOUND" ? (
          <Missing>없는 방송이에요.</Missing>
        ) : (
          <Notice onRetry={refetch}>{error.message}</Notice>
        )}
      </div>
    );
  }
  const isLive = broadcast.status === "LIVE";
  const onAsk = qa.data === true && isLive ? ask : undefined;
  const canOverlay = isLive && !scene && chat.wide && !screen.full && !theater;
  const overlay = canOverlay && chat.active;
  // 실시간으로 소개가 바뀌면 영상 자리에 놓는 사진도 구매 줄과 함께 바뀐다.
  const activeProduct =
    isLive && current?.endedMs === null
      ? broadcast.products.find(({ id }) => id === current.productId)
      : undefined;
  // 이번 방문에서 방송 중인 것이나 끝나는 소식을 확인한 사람. 끊긴 사이에 끝나 종료 소식을 놓쳐도 같다. 시험 방송은 기록하지 않는다.
  const watched = !broadcast.trial && (seenLive || ended !== undefined);
  // 보는 중에 끝나면 고르던 사람이 마저 산다(R-504). 언제까지 받을지는 서버가 정한다.
  const canBuy = !broadcast.trial && (isLive || watched);
  const clicked = (productId: number) => {
    // 서버는 누름을 방송 중과 끝난 뒤 5분까지만 받는다. 지켜본 사람의 것만 보낸다.
    if (watched) sendProductClick(id, productId);
  };
  const openInfo = (productId: number) => {
    inspect(productId);
    clicked(productId);
  };
  const buying: typeof order = {
    ...order,
    open: (product) => {
      // '주문 확인'은 새로 사려는 누름이 아니다. 창을 열면 달라질 수 있어 먼저 본다.
      const asking = order.isUnknown(product.id);
      order.open(product);
      if (!asking) clicked(product.id);
    },
  };
  const cover = isLive && !broadcast.playbackUrl && !broadcast.host && !scene;
  const presenter =
    broadcast.hostId !== broadcast.companyId
      ? (broadcast.hostNickname ?? undefined)
      : undefined;
  const showOthers =
    cover && broadcast.products.length > (activeProduct ? 1 : 0);
  const inspected = broadcast.products.find(({ id }) => id === inspectedId);
  const barProduct = isLive
    ? activeProduct
    : broadcast.products.find((p) => p.id === scene?.productId);
  const replayStarts = new Map<number, number>();
  if (!isLive && hasTimeline && timeline.data?.availability === "READY") {
    for (const mark of timeline.data.marks) {
      const before = replayStarts.get(mark.productId);
      if (before === undefined || before > mark.offsetMs)
        replayStarts.set(mark.productId, mark.offsetMs);
    }
  }
  const list = () => {
    inspect(undefined);
    setChosenTab("products");
    if (screen.full) setPanel(true);
    setWide(false);
  };
  return (
    <div
      ref={screen.root}
      className={SCREEN}
      // 토스 창은 이 화면의 바깥에 뜬다. 가려진 버튼이 키보드로 눌리지 않게 한다.
      inert={!!order.payUntil}
      data-expanded={screen.full || undefined}
      data-wide={theater || undefined}
      data-panel={(screen.full && !screen.product && panel) || undefined}
      data-chat-side={overlay ? chat.settings.side : undefined}
      style={chat.style}
    >
      <div className={STAGE}>
        <div className="big-screen relative isolate overflow-hidden bg-gray-900 lg:rounded-xl">
          <VideoArea
            live={live}
            controls={{
              id,
              full: screen.full,
              expandProduct: screen.expandProduct,
              wide: theater,
              canWiden: chat.wide,
              toggleFull: () => {
                setPanel(false);
                screen.toggle();
              },
              toggleWide: () => setWide(!wide),
              panel: panel ? selected : undefined,
              selectPanel,
              hasTimeline,
              isLive,
              guide: playback
                ? {
                    startedAt: broadcast.startedAt,
                    products: broadcast.products,
                    marks: timeline.data?.marks ?? [],
                    offsetMs:
                      playback.productId === null ? 0 : playback.offsetMs,
                    productId: playback.productId,
                    remember: (seconds) => {
                      lastPosition.current = seconds;
                    },
                    initial: selection?.resume,
                    undo: selection?.previous && {
                      at:
                        (selection.previous.scene.productId === null
                          ? 0
                          : selection.previous.scene.offsetMs) +
                        selection.previous.position * 1000,
                      go: () => {
                        const back = selection.previous;
                        if (!back) return;
                        sceneRequest.current++;
                        setScene({
                          scene: back.scene,
                          status: broadcast.status,
                          resume: back.position,
                        });
                      },
                    },
                  }
                : undefined,
            }}
            broadcast={broadcast}
            presenter={showOthers ? presenter : undefined}
            reconnecting={
              live.connection === "lost" && broadcast.status !== "ENDED"
            }
            product={activeProduct}
            sound={sound}
            onInspect={openInfo}
            scene={playback}
            onScenePlay={(played) => {
              if (watched) sendSceneView(id, played);
            }}
            onPlayFull={
              fullReplay
                ? () => {
                    sceneRequest.current++;
                    setScene({
                      scene: { productId: null, url: fullReplay.url },
                      status: "ENDED",
                    });
                  }
                : undefined
            }
            onProducts={list}
            onBackToLive={backToLive}
            onSceneEnd={(finished) =>
              setScene((current) =>
                current?.scene === finished ? undefined : current,
              )
            }
          />
          {canOverlay && (
            <div className="viewer-chat-layer">
              <div className="contents" ref={setChatRoot} />
              <ChatOverlayControls chat={chat} />
            </div>
          )}
        </div>
        <CurrentProductBar
          onAsk={onAsk}
          seller={broadcast.companyNickname}
          status={broadcast.status}
          hasProducts={broadcast.products.length > 0}
          replaying={isLive && !!scene}
          archive={
            archive
              ? (timeline.data?.availability ??
                (timeline.error ? "FAILED" : "LOADING"))
              : undefined
          }
          durationMs={fullReplay?.durationMs}
          onChapters={
            selected === "timeline" ||
            (!hasTimeline && (timeline.data || !timeline.error))
              ? undefined
              : () => {
                  if (timeline.error) void timeline.refetch();
                  if (hasTimeline) setChosenTab("timeline");
                }
          }
          product={barProduct}
          order={broadcast.trial ? undefined : buying}
          onOpen={() => barProduct && openInfo(barProduct.id)}
        />
        <div className="viewer-info flex min-h-14 flex-wrap items-center gap-x-2 px-3 min-[400px]:px-4 lg:min-h-16 lg:gap-x-3 lg:px-1">
          {!cover && broadcast.companyNickname && (
            <span
              aria-hidden="true"
              className="hidden size-12 shrink-0 place-items-center rounded-full bg-brand-50 text-heading-20 font-extrabold text-brand-600 lg:grid"
            >
              {Array.from(broadcast.companyNickname)[0]}
            </span>
          )}
          <div className="min-w-0 flex-1">
            {!cover && (
              <h1
                className="truncate text-title-16 font-extrabold lg:text-heading-20 xl:text-heading-24"
                title={broadcast.title}
              >
                {broadcast.title}
              </h1>
            )}
            {showOthers && (
              <MoreProducts
                seller={broadcast.companyNickname}
                products={broadcast.products}
                currentId={activeProduct?.id}
                onInspect={openInfo}
                onList={list}
              />
            )}
            <ProfileLinks show={broadcast} />
          </div>
          {broadcast.status !== "SCHEDULED" && (
            <LikeButton broadcastId={id} open={isLive} live={live} />
          )}
        </div>
      </div>
      <div className={PANEL}>
        <Tabs
          selected={overlay && selected === "chat" ? "products" : selected}
          onSelect={(next) => {
            // 채팅 탭을 직접 선택하면 옆의 채팅창으로 돌아온다.
            if (next === "chat" && overlay) chat.change({ enabled: false });
            setChosenTab(next);
          }}
          tabs={[
            {
              name: "chat",
              label: "채팅",
              icon: <ChatIcon />,
              children: (
                <ChatArea
                  productQa={!!onAsk}
                  currentProductId={activeProduct?.id}
                  broadcast={broadcast}
                  notice={notice}
                  live={live}
                  replaying={isLive && !!scene}
                  overlay={overlay ? chatRoot : null}
                  overlaySize={overlay ? chat.settings.size : undefined}
                />
              ),
            },
            ...(testing
              ? [
                  {
                    name: "test" as const,
                    label: "테스트",
                    icon: <TestIcon />,
                    children: (
                      <TestPanel
                        broadcast={broadcast}
                        currentId={activeProduct?.id}
                        live={live}
                        trialId={trialId}
                      />
                    ),
                  },
                ]
              : []),
            {
              name: "products",
              label: "상품",
              icon: <ProductsIcon className="size-5" />,
              count: broadcast.products.length,
              children: (
                <>
                  {overlay && <NoticeBar notice={notice} viewer />}
                  <ProductArea
                    onAsk={onAsk}
                    broadcast={broadcast}
                    current={current}
                    onInspect={openInfo}
                    onExpand={clicked}
                    introduced={introduced}
                    scene={scene}
                    onOpenScene={openScene}
                    replayStarts={replayStarts}
                    order={buying}
                    canBuy={canBuy}
                  />
                </>
              ),
            },
            ...(hasTimeline
              ? [
                  {
                    name: "timeline" as const,
                    label: "타임라인",
                    icon: <ChaptersIcon />,
                    children: (
                      <LiveTimeline
                        broadcast={broadcast}
                        timeline={timeline}
                        currentId={activeProduct?.id}
                        scene={scene}
                        onInspect={openInfo}
                        onOpen={openScene}
                      />
                    ),
                  },
                ]
              : []),
          ]}
        />
      </div>
      {order.payUntil && <PayDeadline until={order.payUntil} />}
      {asking && !order.sheet && !order.payUntil && (
        <ProductQa
          live
          broadcastId={id}
          product={asking}
          onClose={() => ask(undefined)}
        />
      )}
      {inspected && !order.sheet && !order.payUntil && (
        <ProductSheet
          key={inspected.id}
          product={inspected}
          modelUrl={!scene ? aiModelUrl(broadcast, inspected) : undefined}
          seller={broadcast.companyNickname}
          order={buying}
          canBuy={canBuy}
          count={broadcast.products.length}
          onList={list}
          onClose={() => inspect(undefined)}
        />
      )}
      {order.sheet && (
        <OrderSheet
          {...order.sheet}
          seller={broadcast.companyNickname}
          onChoose={order.choose}
          onChooseAddress={order.chooseAddress}
          onConfirm={order.confirm}
          onLeave={order.keep}
          onReload={order.reload}
          onClose={order.close}
        />
      )}
    </div>
  );
}
