import { ProductLoading } from "../ui/Loading";
import { useInfiniteQuery } from "@tanstack/react-query";
import type { ReactNode } from "react";
import { productsQuery } from "../api/queries";
import type { ProductFilter } from "../api/products";
import { NextProducts } from "../ui/NextProducts";
import { CARD_GRID, Notice } from "../ui/parts";
import { ToTop } from "../ui/ToTop";
import { useOnAir } from "./useOnAir";
import { ProductCard } from "./ProductCard";

type Props = {
  /** 없으면 전체 상품이다. */
  filter?: ProductFilter;
  /** 상품이 하나도 없을 때의 글. */
  empty: string;
  /** 상품이 하나도 없을 때 할 일 하나. */
  emptyAction?: ReactNode;
};

/** 이어서 더 볼 수 있는 상품 목록. 순서를 고르지 않았으면 최근에 올린 것이 앞에 온다. */
export function ProductList({ filter, empty, emptyAction }: Props) {
  const list = useInfiniteQuery({
    ...productsQuery(filter),
    // 순서나 가격을 바꾸는 동안 목록이 사라지면 아래에 있던 화면이 위로 튀어 오른다.
    // 빈 목록은 남기지 않는다. 아직 읽는 중인데 상품이 없다고 말하게 된다.
    placeholderData: (before) =>
      before?.pages[0]?.products.length ? before : undefined,
  });
  const { data, error, refetch, isPlaceholderData } = list;
  // 보는 사이에 팔리거나 가격이 바뀐 상품은 자리가 옮겨져 다음 묶음에 또 올 수 있다.
  const seen = new Set<number>();
  const products = data?.pages
    .flatMap((page) => page.products)
    .filter(({ id }) => !seen.has(id) && seen.add(id));
  const isOnAir = useOnAir();

  return (
    <>
      {!products &&
        (error ? (
          <Notice onRetry={refetch}>{error.message}</Notice>
        ) : (
          <ProductLoading />
        ))}
      {products?.length === 0 && <Notice action={emptyAction}>{empty}</Notice>}
      {products && products.length > 0 && (
        <ul
          aria-busy={isPlaceholderData}
          className={`${CARD_GRID} aria-busy:opacity-50`}
        >
          {products.map((product) => (
            <li key={product.id}>
              <ProductCard
                product={product}
                onAir={isOnAir(product.broadcastId)}
                to={`/products/${product.id}`}
                seller={product.companyNickname}
              />
            </li>
          ))}
        </ul>
      )}
      <NextProducts {...list} />
      <ToTop />
    </>
  );
}
