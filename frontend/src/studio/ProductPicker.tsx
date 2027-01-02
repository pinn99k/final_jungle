import { type ReactNode, useEffect, useRef } from "react";
import { Link } from "react-router";
import type { MyProduct } from "../api/products";
import { comma, won } from "../ui/format";
import { Button, FOCUS } from "../ui/parts";

const LIST = "picker-list divide-y divide-gray-200 empty:hidden";

type Props = {
  products: MyProduct[];
  /** 담은 상품의 번호. 앞에 있는 것부터 소개한다. */
  picked: number[];
  onChange: (picked: number[]) => void;
  /** 순서를 AI가 정하면 순서를 보이거나 바꾸지 않는다. */
  unordered?: boolean;
};

/** 방송에서 소개할 상품을 담고 순서를 정하는 칸. */
export function ProductPicker({
  products,
  picked,
  onChange,
  unordered,
}: Props) {
  const chosen = picked.flatMap(
    (id) => products.find((product) => product.id === id) ?? [],
  );
  const rest = products.filter(({ id }) => !picked.includes(id));

  const area = useRef<HTMLDivElement>(null);
  const focusNext = useRef<string[]>([]);

  // 누른 버튼이 사라지거나 막히면 키보드로 쓰는 사람이 처음부터 다시 찾아와야 한다. 이어서 누를 버튼으로 옮긴다.
  useEffect(() => {
    for (const name of focusNext.current) {
      const button = area.current?.querySelector<HTMLButtonElement>(
        `[data-focus="${name}"]:enabled`,
      );
      if (button) {
        button.focus();
        break;
      }
    }
    focusNext.current = [];
  }, [picked]);

  const change = (next: number[], ...focus: string[]) => {
    focusNext.current = focus;
    onChange(next);
  };
  const swap = (upper: number, ...focus: string[]) => {
    const next = [...picked];
    [next[upper], next[upper + 1]] = [next[upper + 1], next[upper]];
    change(next, ...focus);
  };
  /** 지워질 줄의 다음 줄, 없으면 앞줄. */
  const beside = (list: MyProduct[], index: number, action: string) =>
    [list[index + 1], list[index - 1]].flatMap((product) =>
      product ? [`${action}-${product.id}`] : [],
    );

  if (products.length === 0) {
    return (
      <p className="text-body-14 text-gray-500">
        올린 상품이 없어요. 상품 없이도 방송할 수 있어요.{" "}
        <Link
          to="/products/new"
          className={`inline-flex min-h-11 items-center text-gray-900 underline ${FOCUS}`}
        >
          상품 올리기
        </Link>
      </p>
    );
  }
  return (
    <div className="product-picker" ref={area}>
      <ol
        aria-label={unordered ? "담은 상품" : "소개할 상품 순서"}
        className={`${LIST} bg-brand-50`}
      >
        {chosen.map((product, index) => (
          <Row
            key={product.id}
            product={product}
            order={unordered ? undefined : index + 1}
          >
            {!unordered && (
              <>
                <Button
                  tone="plain"
                  disabled={index === 0}
                  aria-label={`${product.name} 위로`}
                  data-focus={`up-${product.id}`}
                  onClick={() =>
                    swap(index - 1, `up-${product.id}`, `down-${product.id}`)
                  }
                >
                  위로
                </Button>
                <Button
                  tone="plain"
                  disabled={index === chosen.length - 1}
                  aria-label={`${product.name} 아래로`}
                  data-focus={`down-${product.id}`}
                  onClick={() =>
                    swap(index, `down-${product.id}`, `up-${product.id}`)
                  }
                >
                  아래로
                </Button>
              </>
            )}
            <Button
              tone="plain"
              aria-label={`${product.name} 빼기`}
              data-focus={`remove-${product.id}`}
              onClick={() =>
                change(
                  picked.filter((id) => id !== product.id),
                  ...beside(chosen, index, "remove"),
                  `add-${product.id}`,
                )
              }
            >
              빼기
            </Button>
          </Row>
        ))}
      </ol>
      {rest.length > 0 && (
        <>
          <p
            className={`mb-2 text-caption-13 font-bold text-gray-500 ${chosen.length ? "mt-6" : ""}`}
          >
            담을 수 있는 상품 {rest.length}개
          </p>
          <ul aria-label="담을 수 있는 상품" className={LIST}>
            {rest.map((product, index) => (
              <Row key={product.id} product={product}>
                <Button
                  tone="plain"
                  aria-label={`${product.name} 담기`}
                  data-focus={`add-${product.id}`}
                  onClick={() =>
                    change(
                      [...picked, product.id],
                      ...beside(rest, index, "add"),
                      `remove-${product.id}`,
                    )
                  }
                >
                  담기
                </Button>
              </Row>
            ))}
          </ul>
        </>
      )}
    </div>
  );
}

function Row({
  product,
  order,
  children,
}: {
  product: MyProduct;
  order?: number;
  children: ReactNode;
}) {
  return (
    <li className="picker-row flex flex-wrap items-center gap-3">
      <div
        className={`flex min-w-0 flex-1 items-center gap-3 ${order ? "basis-48" : ""}`}
      >
        {order && (
          <b className="w-6 shrink-0 text-center text-title-16 font-extrabold text-brand-600 tabular-nums">
            {order}
          </b>
        )}
        <span className="work-thumbnail size-14 shrink-0">
          <img
            loading="lazy"
            src={product.imageUrl}
            alt=""
            className="size-full"
          />
        </span>
        <span className="min-w-0 flex-1 break-keep wrap-anywhere">
          <b className="line-clamp-2 text-body-15">{product.name}</b>
          <span className="text-body-14 text-gray-500 tabular-nums">
            {won(product.price)} ·{" "}
            {product.stock > 0 ? `재고 ${comma(product.stock)}개` : "품절"}
          </span>
        </span>
      </div>
      <div className="ml-auto flex shrink-0 gap-1">{children}</div>
    </li>
  );
}
