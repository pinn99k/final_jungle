import { type ReactNode, useState } from "react";
import type {
  Broadcast,
  BroadcastProduct,
  CurrentProduct,
  Scene,
} from "../api/broadcasts";
import { AddedBar } from "../cart/AddedBar";
import type { useAddToCart } from "../cart/useAddToCart";
import { BuyButton } from "../order/BuyButton";
import { isSoldOut, type useOrder } from "../order/useOrder";
import { ProductFacts } from "../products/ProductFacts";
import { Badges } from "../ui/Badges";
import { won } from "../ui/format";
import { CartIcon } from "../ui/icons";
import { Button, FOCUS } from "../ui/parts";
import { SceneButton } from "./SceneButton";
import { StockLeft } from "./StockLeft";

type Props = {
  broadcast: Broadcast;
  current: CurrentProduct | null;
  /** 한 번이라도 소개한 상품의 번호. */
  introduced: Set<number>;
  /** 지금 보고 있는 지난 장면. */
  scene: Scene | undefined;
  onOpenScene: (productId: number) => Promise<void>;
  order: ReturnType<typeof useOrder>;
  cart: ReturnType<typeof useAddToCart>;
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
  order,
  cart,
  canBuy,
}: Props) {
  // 끝난 방송이거나 설명을 끝냈으면 '지금' 소개하는 상품이 없다.
  const currentId =
    broadcast.status === "LIVE" && current?.endedMs === null
      ? current.productId
      : undefined;
  // 보는 사이에 품절된 것은 뒤로 보내지 않는다. 아래의 상품이 올라와, 누르려던 것과 다른 것을 누르게 된다.
  const [soldOutAtFirst] = useState(
    () => new Set(broadcast.products.filter(isSoldOut).map(({ id }) => id)),
  );
  const place = ({ id }: BroadcastProduct) => {
    if (id === currentId) return 0;
    return soldOutAtFirst.has(id) ? 2 : 1;
  };
  const products = broadcast.products.toSorted((a, b) => place(a) - place(b));

  return (
    <section aria-label="상품" className="p-4">
      {products.length === 0 ? (
        <p className="mb-3 text-body-14 text-dark-muted">
          이 방송에는 상품이 없어요.
        </p>
      ) : (
        <ul className="mb-3 grid gap-2">
          {products.map((product) => (
            <Item
              key={product.id}
              product={product}
              seller={broadcast.companyNickname}
              isCurrent={product.id === currentId}
            >
              <div className="flex items-start gap-2">
                {broadcast.status === "LIVE" && broadcast.recorded && (
                  <SceneButton
                    product={product}
                    introduced={introduced.has(product.id)}
                    watching={scene?.productId === product.id}
                    onOpen={onOpenScene}
                  />
                )}
                {/* 답을 못 받은 주문은 살 수 없게 된 뒤에도 물어볼 수 있어야 한다. */}
                {(canBuy || order.isUnknown(product.id)) && (
                  <div className="mt-2 ml-auto flex shrink-0 gap-2">
                    <Button
                      tone="plain"
                      title="장바구니 담기"
                      aria-label={`${product.name} 장바구니 담기`}
                      disabled={isSoldOut(product)}
                      onClick={() => {
                        const { name, options } = product;
                        const broadcastId = broadcast.id;
                        // 색이나 크기가 여럿이면 구매 창에서 고르고 담는다.
                        if (options.length > 1) order.open(product);
                        else {
                          cart.add(
                            { optionId: options[0].id, broadcastId },
                            name,
                          );
                        }
                      }}
                      className="w-11 px-0!"
                    >
                      <CartIcon />
                    </Button>
                    {/* 칠한 버튼은 영상 아래의 '구매' 하나다. */}
                    <BuyButton product={product} order={order} tone="plain" />
                  </div>
                )}
              </div>
            </Item>
          ))}
        </ul>
      )}
      <AddedBar added={cart} newTab />
    </section>
  );
}

type ItemProps = {
  product: BroadcastProduct;
  seller: string;
  isCurrent: boolean;
  children: ReactNode;
};

function Item({ product, seller, isCurrent, children }: ItemProps) {
  return (
    <li
      aria-current={isCurrent || undefined}
      className={`rounded-xl border bg-dark-panel px-3 pt-3 pb-1 ${isCurrent ? "border-dark-text" : "border-dark-line"}`}
    >
      <div className="flex gap-3">
        <img
          src={product.imageUrl}
          alt=""
          className="size-20 shrink-0 rounded-lg bg-dark-placeholder object-cover"
        />
        <div className="min-w-0 text-body-15 wrap-anywhere">
          {isCurrent && (
            <b className="block text-caption-13 text-brand-400">지금 소개 중</b>
          )}
          <span className="block">{product.name}</span>
          <span className="flex flex-wrap items-center gap-2">
            <b className="text-title-16 font-extrabold tabular-nums">
              {won(product.price)}
            </b>
            {/* 보는 사이에 품절돼도 줄이 늘지 않게 남은 수량의 자리에 둔다. */}
            {isSoldOut(product) ? (
              <Badges soldOut />
            ) : (
              <StockLeft product={product} />
            )}
          </span>
        </div>
      </div>
      {children}
      {/* 소개가 시작되면 펴지고, 다음 상품으로 넘어가거나 설명을 끝내면 접힌다. */}
      <details open={isCurrent}>
        <summary
          className={`flex min-h-11 cursor-pointer items-center text-body-14 underline ${FOCUS}`}
        >
          상품 정보
        </summary>
        <ProductFacts
          product={product}
          seller={seller}
          className="mb-2 gap-x-3 gap-y-1 text-body-14"
        />
      </details>
    </li>
  );
}
