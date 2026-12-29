import type { BroadcastProduct, BroadcastStatus } from "../api/broadcasts";
import { BuyButton } from "../order/BuyButton";
import type { useOrder } from "../order/useOrder";
import { won } from "../ui/format";
import { productName } from "../products/productCopy";
import { NextIcon, ProductsIcon } from "../ui/icons";
import { LinkButton } from "../ui/parts";
import { BroadcastThumbnail } from "./Poster";
import { StockLeft } from "./StockLeft";

const EMPTY: Record<BroadcastStatus, string> = {
  SCHEDULED: "방송이 시작되면 소개하는 상품이 나와요",
  LIVE: "지금 소개하는 상품이 없어요",
  ENDED: "상품 탭에서 이 방송의 상품을 확인하세요.",
};

type Props = {
  seller: string;
  status: BroadcastStatus;
  hasProducts: boolean;
  product: BroadcastProduct | undefined;
  order: ReturnType<typeof useOrder>;
  onOpen: () => void;
};

/** 영상 바로 아래에 늘 보이는, 지금 소개하는 상품. 영상을 보면서 자세한 정보를 읽거나 산다. */
export function CurrentProductBar({
  seller,
  status,
  hasProducts,
  product,
  order,
  onOpen,
}: Props) {
  if (!product) {
    // 방송이 시작되고, 첫 상품을 소개하고, 끝나는 순간에 아래의 채팅이 밀리지 않게 같은 높이를 지킨다.
    return (
      <div className="flex h-20 items-center gap-3 border-b border-gray-200 bg-white px-3 text-body-14 font-semibold break-keep text-gray-500 @min-[400px]/stage:px-4 lg:rounded-xl lg:border lg:border-peach lg:bg-cream/55 lg:text-body-15">
        <span className="hidden size-14 shrink-0 place-items-center rounded-lg bg-peach text-fruit-ink lg:grid">
          <ProductsIcon />
        </span>
        <p className="flex-1">
          {hasProducts ? EMPTY[status] : "이 방송에는 상품이 없어요."}
        </p>
        {status === "ENDED" && (
          <LinkButton to="/" className="shrink-0 gap-1 max-sm:px-3!">
            다른 방송 보기 <NextIcon className="size-4" />
          </LinkButton>
        )}
      </div>
    );
  }
  return (
    <div className="flex h-20 items-center gap-2 border-b border-gray-200 bg-white pr-3 lg:border lg:bg-cream/55 lg:border-peach @min-[400px]/stage:gap-3 @min-[400px]/stage:pr-4 lg:rounded-xl">
      <button
        type="button"
        aria-haspopup="dialog"
        aria-label={`지금 소개 중 ${product.name} ${won(product.price)} 상품 정보`}
        onClick={onOpen}
        className="group flex h-full min-w-0 flex-1 items-center gap-2 rounded-lg pl-3 text-left @min-[400px]/stage:gap-3 @min-[400px]/stage:pl-4 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-gray-900"
      >
        <span className="size-14 shrink-0 overflow-hidden rounded-lg bg-gray-100 @min-[360px]/stage:size-15">
          <BroadcastThumbnail
            image={product.imageUrl}
            className="size-full motion-safe:transition-transform motion-safe:duration-200 motion-safe:group-hover:scale-105"
          />
        </span>
        <span className="@container min-w-0 flex-1">
          <span className="flex items-center gap-1.5 text-caption-12 font-extrabold text-berry">
            <span className="size-1.5 rounded-full bg-signal" />
            지금 소개 중
          </span>
          <span className="block truncate text-body-14 font-bold md:text-title-16 group-hover:underline underline-offset-4">
            {productName(product.name, seller)}
          </span>
          <span className="flex items-center gap-2">
            <b className="shrink-0 whitespace-nowrap text-title-16 font-extrabold tabular-nums md:text-heading-20 @max-[360px]/stage:text-body-14">
              {won(product.price)}
            </b>
            <span className="hidden @min-[11rem]:inline">
              <StockLeft product={product} />
            </span>
          </span>
        </span>
        <span className="flex shrink-0 items-center gap-1 text-body-14 font-bold text-brand-600">
          <span className="hidden lg:inline">상품 정보</span>
          <NextIcon className="size-4 motion-safe:transition-transform motion-safe:group-hover:translate-x-0.5" />
        </span>
      </button>
      <BuyButton
        product={product}
        order={order}
        className="min-h-12 min-w-17 whitespace-nowrap max-sm:px-3! @min-[370px]/stage:min-w-20 lg:min-h-14 lg:min-w-36"
      />
    </div>
  );
}
