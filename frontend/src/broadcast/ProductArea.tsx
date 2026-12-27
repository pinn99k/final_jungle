import type { ReactNode } from "react";
import type {
  Broadcast,
  BroadcastProduct,
  CurrentProduct,
  Scene,
} from "../api/broadcasts";
import { BuyButton } from "../order/BuyButton";
import { isSoldOut, type useOrder } from "../order/useOrder";
import { Badges } from "../ui/Badges";
import { won } from "../ui/format";
import { FOCUS } from "../ui/parts";
import { SceneButton } from "./SceneButton";

type Props = {
  broadcast: Broadcast;
  current: CurrentProduct | null;
  /** 한 번이라도 소개한 상품의 번호. */
  introduced: Set<number>;
  /** 지금 보고 있는 지난 장면. */
  scene: Scene | undefined;
  onOpenScene: (productId: number) => Promise<void>;
  /** 살 수 없는 때(시작 전, 이미 끝난 방송)면 undefined. */
  order: ReturnType<typeof useOrder> | undefined;
};

/** 상품 자리. 소개하는 상품이 맨 앞에, 품절된 상품은 뒤에 온다. */
export function ProductArea({
  broadcast,
  current,
  introduced,
  scene,
  onOpenScene,
  order,
}: Props) {
  // 끝난 방송이거나 설명을 끝냈으면 '지금' 소개하는 상품이 없다.
  const currentId =
    broadcast.status === "LIVE" && current?.endedMs === null
      ? current.productId
      : undefined;
  const place = (product: BroadcastProduct) => {
    if (product.id === currentId) return 0;
    return isSoldOut(product) ? 2 : 1;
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
                {order && (
                  <BuyButton
                    product={product}
                    order={order}
                    // 칠한 버튼은 영상 아래의 '구매' 하나다.
                    tone="plain"
                    className="mt-2 ml-auto"
                  />
                )}
              </div>
            </Item>
          ))}
        </ul>
      )}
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
  const facts = [
    ["파는 곳", seller],
    ["소재", product.material],
    ["세탁 방법", product.care],
    ["사이즈", product.sizeGuide],
  ].filter(([, value]) => value);

  return (
    <li
      aria-current={isCurrent || undefined}
      className={`border bg-dark-panel px-3 pt-3 pb-1 ${isCurrent ? "border-dark-text" : "border-dark-line"}`}
    >
      <div className="flex gap-3">
        <img
          src={product.imageUrl}
          alt=""
          className="size-20 shrink-0 bg-dark-placeholder object-cover"
        />
        <div className="min-w-0 text-body-15 wrap-anywhere">
          {isCurrent && (
            <b className="block text-caption-13 text-brand-400">지금 소개 중</b>
          )}
          <span className="block">{product.name}</span>
          <b className="block text-title-16 tabular-nums">
            {won(product.price)}
          </b>
          {isSoldOut(product) && <Badges soldOut />}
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
        <dl className="mb-2 grid grid-cols-[auto_1fr] gap-x-3 gap-y-1 text-body-14">
          {facts.map(([name, value]) => (
            <div key={name} className="contents">
              <dt className="text-dark-muted">{name}</dt>
              <dd className="wrap-anywhere whitespace-pre-line">{value}</dd>
            </div>
          ))}
        </dl>
      </details>
    </li>
  );
}
