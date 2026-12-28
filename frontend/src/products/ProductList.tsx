import { useInfiniteQuery, useQuery } from "@tanstack/react-query";
import { liveBroadcastsQuery, productsQuery } from "../api/queries";
import type { ProductFilter } from "../api/products";
import { Button, CARD_GRID, Notice, Skeleton } from "../ui/parts";
import { ToTop } from "../ui/ToTop";
import { ProductCard } from "./ProductCard";

type Props = {
  /** 없으면 전체 상품이다. */
  filter?: ProductFilter;
  /** 상품이 하나도 없을 때의 글. */
  empty: string;
};

/** 이어서 더 볼 수 있는 상품 목록. 최근에 올린 것이 앞에 온다. */
export function ProductList({ filter, empty }: Props) {
  const {
    data,
    error,
    refetch,
    hasNextPage,
    fetchNextPage,
    isFetchingNextPage,
    isFetchNextPageError,
  } = useInfiniteQuery(productsQuery(filter));
  const products = data?.pages.flatMap((page) => page.products);
  // 상품 목록은 잠시 묵혀 두므로 그사이 끝난 방송이 남아 있다. 화면이 다시 읽는 방송 목록에 맞춘다.
  const { data: live } = useQuery(liveBroadcastsQuery);
  const isOnAir = (broadcastId: number | null) =>
    broadcastId !== null &&
    (!live || live.some((broadcast) => broadcast.id === broadcastId));

  return (
    <>
      {!products &&
        (error ? (
          <Notice onRetry={refetch}>{error.message}</Notice>
        ) : (
          <LoadingProducts />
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
      {hasNextPage && (
        <div className="mt-10 flex flex-col items-center gap-2">
          <Button
            tone="plain"
            onClick={() => fetchNextPage()}
            disabled={isFetchingNextPage}
            className="min-w-36"
          >
            {isFetchingNextPage ? "불러오는 중" : "상품 더 보기"}
          </Button>
          {isFetchNextPageError && (
            <p role="alert" className="text-body-14 text-danger">
              상품을 더 불러오지 못했어요. 다시 눌러 주세요.
            </p>
          )}
        </div>
      )}
      <ToTop />
    </>
  );
}

/** 상품 카드와 같은 자리를 잡아 둔다. */
export function LoadingProducts() {
  return (
    <div role="status" className={CARD_GRID}>
      <span className="sr-only">상품을 불러오는 중</span>
      {Array.from({ length: 8 }, (_, index) => (
        <div key={index} className="grid gap-2">
          <Skeleton className="aspect-square" />
          <Skeleton className="mt-1 h-4 w-1/3" />
          <Skeleton className="h-5 w-4/5" />
          <Skeleton className="h-5 w-1/2" />
        </div>
      ))}
    </div>
  );
}
