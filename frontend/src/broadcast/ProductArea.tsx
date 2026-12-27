import type { ReactNode } from "react";
import type {
  Broadcast,
  BroadcastProduct,
  CurrentProduct,
  Scene,
} from "../api/broadcasts";
import { won } from "../ui/format";
import { Todo } from "../ui/parts";
import { SceneButton } from "./SceneButton";

type Props = {
  broadcast: Broadcast;
  current: CurrentProduct | null;
  /** 한 번이라도 소개한 상품의 번호. */
  introduced: Set<number>;
  /** 지금 보고 있는 지난 장면. */
  scene: Scene | undefined;
  onOpenScene: (productId: number) => Promise<void>;
};

const isSoldOut = ({ options }: BroadcastProduct) =>
  options.every(({ stock }) => stock === 0);

/** 상품 자리. 소개하는 상품이 맨 앞에, 품절된 상품은 뒤에 온다. */
export function ProductArea({
  broadcast,
  current,
  introduced,
  scene,
  onOpenScene,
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
    <section aria-labelledby="products" className="mb-3">
      <h2 id="products" className="mb-2 font-bold">
        상품
      </h2>
      {products.length === 0 ? (
        <p className="mb-3 text-sm text-neutral-600">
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
              {broadcast.status === "LIVE" && broadcast.recorded && (
                <SceneButton
                  product={product}
                  introduced={introduced.has(product.id)}
                  watching={scene?.productId === product.id}
                  onOpen={onOpenScene}
                />
              )}
            </Item>
          ))}
        </ul>
      )}
      <Todo flow="플로우 4. 방송 보면서 사기">남은 수량, 구매 버튼</Todo>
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
      className={`rounded-lg border bg-white p-3 ${isCurrent ? "border-neutral-900" : "border-neutral-200"}`}
    >
      <div className="flex gap-3">
        <img
          src={product.imageUrl}
          alt=""
          className="size-20 shrink-0 rounded-md bg-neutral-100 object-cover"
        />
        <div className="min-w-0 wrap-anywhere">
          {isCurrent && (
            <b className="block text-sm text-red-700">지금 소개 중</b>
          )}
          <span className="block">{product.name}</span>
          <b className="block">{won(product.price)}</b>
          {isSoldOut(product) && (
            <span className="block text-sm text-neutral-600">품절</span>
          )}
        </div>
      </div>
      {children}
      {/* 소개가 시작되면 펴지고, 다음 상품으로 넘어가거나 설명을 끝내면 접힌다. */}
      <details open={isCurrent}>
        <summary className="flex min-h-11 cursor-pointer items-center text-sm underline">
          상품 정보
        </summary>
        <dl className="grid grid-cols-[auto_1fr] gap-x-3 gap-y-1 text-sm">
          {facts.map(([name, value]) => (
            <div key={name} className="contents">
              <dt className="text-neutral-600">{name}</dt>
              <dd className="wrap-anywhere whitespace-pre-line">{value}</dd>
            </div>
          ))}
        </dl>
      </details>
    </li>
  );
}
