import type { BroadcastProduct, BroadcastStatus } from "../api/broadcasts";
import { BuyButton } from "../order/BuyButton";
import type { useOrder } from "../order/useOrder";
import { won } from "../ui/format";
import { LinkButton } from "../ui/parts";
import { StockLeft } from "./StockLeft";

const EMPTY: Record<BroadcastStatus, string> = {
  SCHEDULED: "방송이 시작되면 소개하는 상품이 나와요",
  LIVE: "지금 소개하는 상품이 없어요",
  ENDED: "다른 방송도 둘러보세요",
};

type Props = {
  status: BroadcastStatus;
  product: BroadcastProduct | undefined;
  order: ReturnType<typeof useOrder>;
  onOpen: () => void;
  className?: string;
};

/** 컴퓨터에서는 영상 아래, 휴대폰에서는 엄지가 닿는 아래쪽에 늘 보이는, 지금 소개하는 상품. */
export function CurrentProductBar({
  status,
  product,
  order,
  onOpen,
  className = "",
}: Props) {
  if (!product) {
    // 방송이 시작되고, 첫 상품을 소개하고, 끝나는 순간에 아래의 채팅이 밀리지 않게 같은 높이를 지킨다.
    return (
      <div
        className={`flex h-20 shrink-0 items-center justify-between gap-3 bg-dark-panel px-4 text-body-14 text-dark-muted lg:h-24 lg:border-b lg:border-dark-line lg:bg-transparent lg:px-0 ${className}`}
      >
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
    <div
      className={`flex h-20 shrink-0 items-center gap-3 bg-dark-panel pr-4 lg:h-24 lg:border-b lg:border-dark-line lg:bg-transparent lg:pr-0 ${className}`}
    >
      <button
        type="button"
        onClick={onOpen}
        className="flex h-full min-w-0 flex-1 items-center gap-3 py-2 pl-4 text-left lg:pl-0 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-dark-text"
      >
        {/* 상품이 바뀌면 높이는 그대로 두고 사진과 글만 부드럽게 바뀐다. */}
        <img
          key={product.imageUrl}
          src={product.imageUrl}
          alt=""
          className="size-14 shrink-0 rounded-lg bg-dark-placeholder object-cover transition-opacity duration-200 motion-safe:starting:opacity-0 lg:size-16"
        />
        <span
          key={product.id}
          className="min-w-0 flex-1 transition-opacity duration-200 motion-safe:starting:opacity-0"
        >
          <span className="sr-only">지금 소개 중</span>
          <span className="block truncate text-body-14">{product.name}</span>
          <span className="flex items-center gap-2">
            <b className="text-heading-20 font-extrabold tabular-nums">
              {won(product.price)}
            </b>
            <StockLeft />
          </span>
        </span>
        <span className="shrink-0 text-body-14 text-dark-muted max-lg:hidden">
          상품 정보
        </span>
      </button>
      <BuyButton
        product={product}
        order={order}
        className="min-h-13 min-w-24 lg:min-w-48"
      />
    </div>
  );
}
