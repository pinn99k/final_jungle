import { useInfiniteQuery } from "@tanstack/react-query";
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
};

/** 이어서 더 볼 수 있는 상품 목록. 최근에 올린 것이 앞에 온다. */
export function ProductList({ filter, empty }: Props) {
  const list = useInfiniteQuery(productsQuery(filter));
  const { data, error, refetch } = list;
  const products = data?.pages.flatMap((page) => page.products);
  const isOnAir = useOnAir();

  return (
    <>
      {!products &&
        (error ? (
          <Notice onRetry={refetch}>{error.message}</Notice>
        ) : (
          <Notice>불러오는 중</Notice>
        ))}
      {products?.length === 0 && <Notice>{empty}</Notice>}
      {products && products.length > 0 && (
        <ul className={CARD_GRID}>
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
