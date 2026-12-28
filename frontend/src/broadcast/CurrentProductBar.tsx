import type { BroadcastProduct, BroadcastStatus } from "../api/broadcasts";
import { BuyButton } from "../order/BuyButton";
import type { useOrder } from "../order/useOrder";
import { won } from "../ui/format";
import { LinkButton } from "../ui/parts";
import { StockLeft } from "./StockLeft";

const EMPTY: Record<BroadcastStatus, string> = {
  SCHEDULED: "방송이 시작되면 소개하는 상품이 나와요",
  LIVE: "지금 소개하는 상품이 없어요",
  ENDED: "상품은 상품 탭에서 볼 수 있어요",
};

type Props = {
  status: BroadcastStatus;
  product: BroadcastProduct | undefined;
  order: ReturnType<typeof useOrder>;
  onOpen: () => void;
};

/** 영상 바로 아래에 늘 보이는, 지금 소개하는 상품. 영상을 보면서 자세한 정보를 읽거나 산다. */
export function CurrentProductBar({ status, product, order, onOpen }: Props) {
  if (!product) {
    // 방송이 시작되고, 첫 상품을 소개하고, 끝나는 순간에 아래의 채팅이 밀리지 않게 같은 높이를 지킨다.
    return (
      <div className="flex h-20 items-center justify-between gap-3 bg-dark-panel px-4 text-body-14 text-dark-muted lg:rounded-xl">
        <p>{EMPTY[status]}</p>
        {status === "ENDED" && (
          <LinkButton to="/" className="shrink-0">
            다른 방송 보기
          </LinkButton>
        )}
      </div>
    );
  }
  return (
    <div className="flex h-20 items-center gap-3 bg-dark-panel pr-4 lg:rounded-xl">
      <button
        type="button"
        onClick={onOpen}
        className="flex h-full min-w-0 flex-1 items-center gap-3 py-2 pl-4 text-left focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-dark-text"
      >
        <img
          src={product.imageUrl}
          alt=""
          className="size-14 shrink-0 rounded-lg bg-dark-placeholder object-cover"
        />
        <span className="min-w-0 flex-1">
          <span className="block text-caption-12 text-brand-400">
            지금 소개 중
          </span>
          <span className="block truncate text-body-14">{product.name}</span>
          <span className="flex items-center gap-2">
            <b className="shrink-0 text-title-16 font-extrabold tabular-nums">
              {won(product.price)}
            </b>
            <StockLeft product={product} />
          </span>
        </span>
        <span className="shrink-0 text-body-14 underline max-sm:hidden">
          상품 정보
        </span>
      </button>
      <BuyButton
        product={product}
        order={order}
        className="min-h-14 lg:min-w-36"
      />
    </div>
  );
}
