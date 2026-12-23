import { Link, useParams } from "react-router";
import { featuredProduct, useBroadcast } from "../api/broadcasts";
import { usePaidOrders } from "../api/orders";
import { LiveBadge } from "../components/LiveBadge";
import { ChatPanel } from "../live/ChatPanel";
import { LiveStage } from "../live/LiveStage";
import { type LivePhase, livePhase } from "../live/phase";
import { ProductBar } from "../live/ProductBar";
import { ViewerNotice } from "../live/ViewerNotice";
import { useLiveStore } from "../live/store";
import { useLiveConnection } from "../live/useLiveConnection";

const chatNotes: Record<Exclude<LivePhase, "live">, string> = {
  before: "방송이 시작되면 채팅을 쓸 수 있어요.",
  ended: "방송이 끝나 채팅을 쓸 수 없어요.",
};

export function LivePage() {
  const { id = "" } = useParams();
  const { data: broadcast, error, isLoading } = useBroadcast(id);
  const lost = useLiveStore((state) => state.connection === "lost");
  const phase = livePhase(broadcast?.status ?? "LIVE");
  const product = broadcast && featuredProduct(broadcast);
  const paidOrders = usePaidOrders(id);
  useLiveConnection(id, !isLoading && phase === "live", "viewer");

  if (error) {
    return (
      <p role="alert" className="p-8">
        {error.message}
      </p>
    );
  }
  return (
    <div className="flex h-full flex-col overflow-y-auto lg:flex-row lg:overflow-hidden">
      <div className="flex shrink-0 flex-col lg:min-h-0 lg:min-w-0 lg:flex-1 lg:shrink">
        <LiveStage phase={phase} startsAt={broadcast?.startsAt} />
        {broadcast && (
          <div className="flex items-center gap-3 px-4 py-2 lg:order-last lg:py-4">
            {phase === "live" && <LiveBadge />}
            <div className="min-w-0">
              <h1 className="truncate font-bold lg:text-xl">
                {broadcast.title}
              </h1>
              <p className="truncate text-[13px] text-dark-muted">
                {broadcast.company} · 쇼호스트 {broadcast.host}
              </p>
            </div>
          </div>
        )}
        <ViewerNotice purchased={paidOrders.length > 0} />
        {product && (
          <ProductBar
            // 소개 상품이 바뀌면 열려 있던 구매 창을 새로 시작한다
            key={product.id}
            broadcast={broadcast}
            product={product}
            phase={phase}
            purchased={paidOrders.some(
              (order) => order.product.id === product.id,
            )}
          />
        )}
      </div>
      <div className="flex min-h-48 flex-1 lg:min-h-0 lg:w-[360px] lg:flex-none">
        <ChatPanel
          footer={
            phase !== "live" ? (
              chatNotes[phase]
            ) : lost ? (
              <p role="status">채팅을 다시 연결하는 중이에요.</p>
            ) : (
              <Link to="/login" className="flex min-h-14 flex-1 items-center">
                로그인하고 채팅 쓰기
              </Link>
            )
          }
        />
      </div>
    </div>
  );
}
