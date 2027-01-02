import { ChangeSignal } from "../ui/ChangeSignal";
import type {
  BroadcastProduct,
  BroadcastStatus,
  Timeline,
} from "../api/broadcasts";
import { AskButton, type QuestionProduct } from "../products/ProductQa";
import { BuyButton } from "../order/BuyButton";
import type { useOrder } from "../order/useOrder";
import { elapsed, won } from "../ui/format";
import { productName } from "../products/productCopy";
import { NextIcon, ProductsIcon } from "../ui/icons";
import { Button, LinkButton } from "../ui/parts";
import { ChaptersIcon } from "./BroadcastIcons";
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
  replaying?: boolean;
  archive?: Timeline["availability"] | "LOADING" | "FAILED";
  durationMs?: number;
  onChapters?: () => void;
  product: BroadcastProduct | undefined;
  /** 살 수 없는 시험 방송이면 없다. */
  order?: ReturnType<typeof useOrder>;
  onAsk?: (product: QuestionProduct) => void;
  onOpen: () => void;
};

/** 영상 바로 아래에 늘 보이는, 지금 소개하는 상품. 영상을 보면서 자세한 정보를 읽거나 산다. */
export function CurrentProductBar({
  seller,
  status,
  hasProducts,
  replaying,
  archive,
  durationMs,
  onChapters,
  product,
  order,
  onOpen,
  onAsk,
}: Props) {
  const ended = status === "ENDED";
  const label = ended
    ? "다시보는 상품"
    : replaying
      ? "실시간 방송 상품"
      : "지금 소개 중";
  if (!product) {
    const hint =
      archive &&
      {
        READY:
          durationMs !== undefined
            ? `전체 영상 ${elapsed(durationMs)}`
            : "상품별 설명을 다시 볼 수 있어요.",
        PREPARING: "녹화 영상을 준비하고 있어요.",
        NONE: "다시보기가 없어요.",
        LOADING: "다시보기를 확인하고 있어요.",
        FAILED: "다시보기를 확인하지 못했어요.",
      }[archive];
    // 방송이 시작되고, 첫 상품을 소개하고, 끝나는 순간에 아래의 채팅이 밀리지 않게 같은 높이를 지킨다.
    return (
      <div className="now-selling flex h-20 items-center gap-3 border-b border-gray-200 bg-white px-3 text-body-14 font-semibold break-keep text-gray-500 @min-[400px]/stage:px-4 lg:rounded-xl lg:border lg:text-body-15">
        <span className="hidden size-14 shrink-0 place-items-center rounded-lg bg-brand-50 text-brand-600 lg:grid">
          {durationMs !== undefined ? <ChaptersIcon /> : <ProductsIcon />}
        </span>
        <p className="flex-1 tabular-nums" role="status">
          {hint ?? (hasProducts ? EMPTY[status] : "이 방송에는 상품이 없어요.")}
        </p>
        {onChapters && (archive === "READY" || archive === "FAILED") ? (
          <Button
            tone={durationMs !== undefined ? "plain" : "primary"}
            onClick={onChapters}
            className="shrink-0 gap-1 max-sm:px-3!"
          >
            {archive === "FAILED" ? "다시 확인" : "장면 고르기"}{" "}
            <NextIcon className="size-4" />
          </Button>
        ) : (
          status === "ENDED" &&
          durationMs === undefined && (
            <LinkButton to="/" className="shrink-0 gap-1 max-sm:px-3!">
              다른 방송 보기 <NextIcon className="size-4" />
            </LinkButton>
          )
        )}
      </div>
    );
  }
  return (
    <div className="now-selling flex h-20 items-center gap-2 border-b border-gray-200 bg-white pr-3 lg:border @min-[400px]/stage:gap-3 @min-[400px]/stage:pr-4 lg:rounded-xl">
      <button
        type="button"
        aria-haspopup="dialog"
        aria-label={`${label} ${product.name} ${won(product.price)} 상품 정보`}
        onClick={onOpen}
        className="group flex h-full min-w-0 flex-1 items-center gap-2 rounded-lg pl-3 text-left @min-[400px]/stage:gap-3 @min-[400px]/stage:pl-4 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-gray-900"
      >
        <span className="work-thumbnail size-13 shrink-0 @min-[400px]/stage:size-15">
          <BroadcastThumbnail image={product.imageUrl} className="size-full" />
        </span>
        <span className="@container grid min-w-0 flex-1 @min-[620px]/stage:grid-cols-[minmax(0,1fr)_auto] @min-[620px]/stage:items-center @min-[620px]/stage:gap-x-4 @min-[620px]/stage:gap-y-1">
          <span className="flex items-center gap-1.5 whitespace-nowrap text-caption-12 font-extrabold text-brand-600 @min-[620px]/stage:text-caption-13">
            <span className="size-1.5 rounded-full bg-current" />
            {label}
          </span>
          <span className="col-start-1 truncate text-body-14 font-bold group-hover:underline underline-offset-4 @min-[540px]/stage:text-title-16 @min-[800px]/stage:text-heading-20">
            <ChangeSignal
              className="max-w-full truncate align-middle"
              value={product.id}
            >
              {productName(product.name, seller)}
            </ChangeSignal>
          </span>
          <span className="flex items-center gap-2 @min-[620px]/stage:col-start-2 @min-[620px]/stage:row-span-2 @min-[620px]/stage:row-start-1 @min-[620px]/stage:flex-col @min-[620px]/stage:items-end @min-[620px]/stage:gap-0.5">
            <b className="shrink-0 whitespace-nowrap text-title-16 font-extrabold tabular-nums @min-[540px]/stage:text-heading-20 @max-[360px]/stage:text-body-14">
              {won(product.price)}
            </b>
            <span className="hidden min-w-0 truncate leading-none @min-[10rem]:inline">
              {!ended && <StockLeft product={product} />}
            </span>
          </span>
        </span>
        <span className="flex shrink-0 items-center gap-1 text-body-14 font-bold text-gray-500 group-hover:text-brand-600">
          <NextIcon className="size-4 @max-[360px]/stage:hidden @min-[620px]/stage:mr-1 motion-safe:transition-transform motion-safe:group-hover:translate-x-0.5" />
        </span>
      </button>
      {onAsk && <AskButton compact product={product} onAsk={onAsk} />}
      {!ended && order && (
        <BuyButton
          product={product}
          order={order}
          className="min-h-12 min-w-17 whitespace-nowrap max-sm:px-3! @min-[370px]/stage:min-w-20 lg:min-h-14 @min-[620px]/stage:min-w-36"
        />
      )}
    </div>
  );
}
