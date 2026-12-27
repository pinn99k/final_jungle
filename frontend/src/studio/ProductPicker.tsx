import type { ReactNode } from "react";
import { Link } from "react-router";
import type { MyProduct } from "../api/products";
import { won } from "../ui/format";
import { Button, FOCUS } from "../ui/parts";

const LIST =
  "divide-y divide-gray-200 border border-gray-200 bg-white empty:hidden";

type Props = {
  products: MyProduct[];
  /** 담은 상품의 번호. 앞에 있는 것부터 소개한다. */
  picked: number[];
  onChange: (picked: number[]) => void;
};

/** 방송에서 소개할 상품을 담고 순서를 정하는 칸. */
export function ProductPicker({ products, picked, onChange }: Props) {
  const chosen = picked.flatMap(
    (id) => products.find((product) => product.id === id) ?? [],
  );
  const rest = products.filter(({ id }) => !picked.includes(id));

  const moveUp = (index: number) => {
    const next = [...picked];
    [next[index - 1], next[index]] = [next[index], next[index - 1]];
    onChange(next);
  };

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
    <>
      <ol className={LIST}>
        {chosen.map((product, index) => (
          <Row key={product.id} product={product} order={index + 1}>
            <Button
              tone="plain"
              disabled={index === 0}
              aria-label={`${product.name} 위로`}
              onClick={() => moveUp(index)}
            >
              위로
            </Button>
            <Button
              tone="plain"
              disabled={index === chosen.length - 1}
              aria-label={`${product.name} 아래로`}
              onClick={() => moveUp(index + 1)}
            >
              아래로
            </Button>
            <Button
              tone="plain"
              aria-label={`${product.name} 빼기`}
              onClick={() => onChange(picked.filter((id) => id !== product.id))}
            >
              빼기
            </Button>
          </Row>
        ))}
      </ol>
      {rest.length > 0 && (
        <>
          <p className="mt-6 mb-2 text-caption-13 text-gray-500">
            담을 수 있는 상품
          </p>
          <ul className={LIST}>
            {rest.map((product) => (
              <Row key={product.id} product={product}>
                <Button
                  tone="plain"
                  aria-label={`${product.name} 담기`}
                  onClick={() => onChange([...picked, product.id])}
                >
                  담기
                </Button>
              </Row>
            ))}
          </ul>
        </>
      )}
    </>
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
    <li className="flex flex-wrap items-center gap-3 p-3">
      <div className="flex min-w-0 flex-1 basis-48 items-center gap-3">
        {order && (
          <b className="w-6 text-center text-body-15 tabular-nums">{order}</b>
        )}
        <img
          src={product.imageUrl}
          alt=""
          className="size-14 bg-gray-100 object-cover"
        />
        <span className="min-w-0 flex-1 break-keep wrap-anywhere">
          <b className="line-clamp-2 text-body-15">{product.name}</b>
          <span className="text-body-14 text-gray-500 tabular-nums">
            {won(product.price)}
          </span>
        </span>
      </div>
      <div className="ml-auto flex gap-2">{children}</div>
    </li>
  );
}
