import { ChangeSignal } from "../ui/ChangeSignal";
import { type ReactNode, useState } from "react";
import type {
  Broadcast,
  BroadcastProduct,
  CurrentProduct,
  Scene,
} from "../api/broadcasts";
import { AddedBar } from "../cart/AddedBar";
import { CartSheet } from "../cart/CartSheet";
import { useAddToCart } from "../cart/useAddToCart";
import { BuyButton } from "../order/BuyButton";
import { isSoldOut, type useOrder } from "../order/useOrder";
import bag from "../products/pictures/fashion.webp";
import { optionName, withOption } from "../products/optionChoice";
import { AskButton, type QuestionProduct } from "../products/ProductQa";
import { ProductFacts } from "../products/ProductFacts";
import { productName } from "../products/productCopy";
import { useProductName } from "../products/useProductName";
import { Badges } from "../ui/Badges";
import { won } from "../ui/format";
import { CartIcon, NextIcon } from "../ui/icons";
import { Button, FOCUS } from "../ui/parts";
import { BroadcastThumbnail } from "./Poster";
import { SceneButton } from "./SceneButton";
import { StockLeft } from "./StockLeft";

type Props = {
  broadcast: Broadcast;
  current: CurrentProduct | null;
  /** 한 번이라도 소개한 상품의 번호. */
  introduced: Set<number>;
  /** 지금 보고 있는 지난 장면. */
  scene: Scene | undefined;
  onInspect: (id: number) => void;
  onAsk?: (product: QuestionProduct) => void;
  /** 손님이 '상품 정보'를 직접 펼쳤을 때. */
  onExpand: (id: number) => void;
  onOpenScene: (productId: number, atMs?: number) => Promise<void>;
  replayStarts: Map<number, number>;
  order: ReturnType<typeof useOrder>;
  /** 이 방송에서 살 수 있는 때인가. 시작 전이거나 이미 끝난 방송이면 아니다. */
  canBuy: boolean;
};

/** 상품 자리. 소개하는 상품이 맨 앞에, 화면을 열 때 품절이던 상품은 뒤에 온다. */
export function ProductArea({
  broadcast,
  current,
  introduced,
  scene,
  onOpenScene,
  onAsk,
  replayStarts,
  onInspect,
  onExpand,
  order,
  canBuy,
}: Props) {
  // 끝난 방송이거나 설명을 끝냈으면 '지금' 소개하는 상품이 없다.
  const currentId =
    broadcast.status === "LIVE" && current?.endedMs === null
      ? current.productId
      : undefined;
  const liveScenes = broadcast.status === "LIVE" && broadcast.recorded;
  // 보는 사이에 품절된 것은 뒤로 보내지 않는다. 아래의 상품이 올라와, 누르려던 것과 다른 것을 누르게 된다.
  const [soldOutAtFirst] = useState(
    () => new Set(broadcast.products.filter(isSoldOut).map(({ id }) => id)),
  );
  const place = ({ id }: BroadcastProduct) => {
    if (id === currentId) return 0;
    return soldOutAtFirst.has(id) ? 2 : 1;
  };
  const products = broadcast.products.toSorted((a, b) => place(a) - place(b));
  const cart = useAddToCart();
  const put = ({ name, options }: BroadcastProduct, optionId: number) => {
    const option = options.find(({ id }) => id === optionId);
    cart.add(
      { optionId, broadcastId: broadcast.id },
      withOption(name, option ? optionName(option) : null),
    );
  };
  /** 색과 크기를 골라 담으려는 상품. */
  const [choosingId, setChoosing] = useState<number>();
  const choosing = products.find(({ id }) => id === choosingId);

  return (
    <section aria-label="상품" className="viewer-goods h-full">
      {products.length === 0 ? (
        <p className="flex h-full flex-col items-center justify-center gap-3 text-body-14 text-gray-500">
          <img
            src={bag}
            alt=""
            className="min-h-0 w-16 max-h-1/2 object-contain"
          />
          이 방송에는 상품이 없어요.
        </p>
      ) : (
        <ul className="divide-y divide-gray-200">
          {products.map((product) => (
            <Item
              key={product.id}
              onInspect={onInspect}
              onAsk={onAsk}
              onExpand={onExpand}
              product={product}
              seller={broadcast.companyNickname}
              recorded={liveScenes || replayStarts.has(product.id)}
              isCurrent={product.id === currentId}
            >
              <div className="flex flex-wrap items-center justify-between gap-x-2 gap-y-1 empty:hidden">
                {(liveScenes || replayStarts.has(product.id)) && (
                  <SceneButton
                    product={product}
                    introduced={
                      replayStarts.has(product.id) || introduced.has(product.id)
                    }
                    watching={scene?.productId === product.id}
                    onOpen={(id) => onOpenScene(id, replayStarts.get(id))}
                  />
                )}
                {/* 답을 못 받은 주문은 살 수 없게 된 뒤에도 물어볼 수 있어야 한다. */}
                {(canBuy || order.isUnknown(product.id)) && (
                  <div
                    className={`ml-auto flex shrink-0 gap-2 ${broadcast.recorded ? "mt-2" : ""}`}
                  >
                    <Button
                      tone="plain"
                      title="장바구니 담기"
                      aria-label={`${product.name} 장바구니 담기`}
                      aria-haspopup={
                        product.options.length > 1 ? "dialog" : undefined
                      }
                      disabled={isSoldOut(product)}
                      onClick={() => {
                        const [only, ...others] = product.options;
                        if (others.length > 0) setChoosing(product.id);
                        else put(product, only.id);
                      }}
                      className="w-11 px-0!"
                    >
                      <CartIcon />
                    </Button>
                    <BuyButton
                      product={product}
                      order={order}
                      // 칠한 버튼은 영상 아래의 '구매' 하나다.
                      tone="plain"
                      className="min-w-14 px-3! text-body-14! enabled:hover:border-gray-900"
                    />
                  </div>
                )}
              </div>
            </Item>
          ))}
        </ul>
      )}
      <AddedBar added={cart} newTab className="mx-3" />
      {choosing && (
        <CartSheet
          key={choosing.id}
          product={choosing}
          seller={broadcast.companyNickname}
          onPut={(optionId) => put(choosing, optionId)}
          onClose={() => setChoosing(undefined)}
        />
      )}
    </section>
  );
}

type ItemProps = {
  product: BroadcastProduct;
  seller: string;
  recorded: boolean;
  isCurrent: boolean;
  children: ReactNode;
  onAsk?: (product: QuestionProduct) => void;
  onInspect: (id: number) => void;
  onExpand: (id: number) => void;
};

function Item({
  product,
  seller,
  recorded,
  isCurrent,
  children,
  onAsk,
  onInspect,
  onExpand,
}: ItemProps) {
  const open = () => onInspect(product.id);
  const { ref, expanded, toggle } = useProductName(product.name);
  return (
    <li aria-current={isCurrent || undefined} className="px-4 pt-4 pb-1">
      <div
        className={
          recorded
            ? "grid grid-cols-1 gap-y-1"
            : "flex items-center gap-3 @max-[280px]/rail:grid @max-[280px]/rail:grid-cols-1 @max-[280px]/rail:gap-2"
        }
      >
        <button
          type="button"
          aria-haspopup="dialog"
          aria-label={`${isCurrent ? "지금 소개 중 " : ""}${product.name} ${won(product.price)}${isSoldOut(product) ? " 품절" : ""} 상세 보기`}
          onClick={open}
          className={`group flex min-w-0 flex-1 items-center gap-2.5 rounded-lg text-left ${FOCUS}`}
        >
          <span
            className={`work-thumbnail size-16 shrink-0 @min-[365px]/rail:size-20 ${isSoldOut(product) ? "opacity-55" : ""}`}
          >
            <BroadcastThumbnail
              image={product.imageUrl}
              className="size-full"
            />
          </span>
          <span className="min-w-0 flex-1 text-body-14 wrap-anywhere @min-[365px]/rail:text-body-15">
            {isCurrent && (
              <span className="mb-1 inline-flex items-center gap-1.5 text-brand-600 text-caption-12 font-extrabold">
                <span className="size-1.5 rounded-full bg-brand-600" /> 지금
                소개 중
              </span>
            )}
            <span
              title={product.name}
              ref={ref}
              className={`${expanded ? "block" : "line-clamp-3"} font-bold break-keep group-hover:underline underline-offset-4`}
            >
              {productName(product.name, seller)}
            </span>
            <span className="mt-1 flex flex-wrap items-center gap-x-1.5 gap-y-1">
              <b className="text-title-16 font-extrabold tabular-nums">
                <ChangeSignal value={product.price}>
                  {won(product.price)}
                </ChangeSignal>
              </b>
              {isSoldOut(product) ? (
                <Badges soldOut />
              ) : (
                <StockLeft product={product} />
              )}
            </span>
          </span>
          <NextIcon className="size-4 text-gray-500 @max-[360px]/rail:hidden group-hover:text-brand-600" />
        </button>
        {children}
      </div>
      {toggle}
      {/* 상품을 바꿀 때만 정보가 저절로 펴지고, 따로 연 상세 창에는 영향을 주지 않는다. */}
      <div className="relative">
        {onAsk && (
          <div className="absolute right-0 top-0">
            <AskButton compact product={product} onAsk={onAsk} />
          </div>
        )}
        <details open={isCurrent} className="group/facts">
          <summary
            // toggle 사건은 저절로 펼쳐질 때도 온다. 누름은 펼쳐지기 전의 open으로 안다.
            onClick={({ currentTarget }) => {
              const details = currentTarget.parentElement as HTMLDetailsElement;
              if (!details.open) onExpand(product.id);
            }}
            className={`flex w-fit min-h-11 cursor-pointer list-none items-center gap-1.5 rounded-lg text-caption-13 font-semibold text-gray-500 hover:underline underline-offset-4 [&::-webkit-details-marker]:hidden ${FOCUS}`}
          >
            상품 정보
            <NextIcon className="size-3.5 rotate-90 group-open/facts:-rotate-90 motion-safe:transition-transform" />
          </summary>
          <ProductFacts
            product={product}
            seller={seller}
            className="mb-3 gap-x-3 gap-y-2 rounded-xl bg-gray-50 p-3 text-body-14"
          />
        </details>
      </div>
    </li>
  );
}
