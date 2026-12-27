import { useInfiniteQuery, useQuery } from "@tanstack/react-query";
import { liveBroadcastsQuery, productsQuery } from "../api/queries";
import { Button, Notice } from "../ui/parts";
import { ProductCard } from "./ProductCard";

/** 방송과 상관없이 둘러보는 상품. 최근에 올린 것이 앞에 온다. */
export function ProductList() {
  const {
    data,
    error,
    refetch,
    hasNextPage,
    fetchNextPage,
    isFetchingNextPage,
    isFetchNextPageError,
  } = useInfiniteQuery(productsQuery);
  const products = data?.pages.flatMap((page) => page.products);
  // 상품 목록은 잠시 묵혀 두므로 그사이 끝난 방송이 남아 있다. 바로 위의 '방송 중'이 새로 읽는 목록에 맞춘다.
  const { data: live } = useQuery(liveBroadcastsQuery);
  const isOnAir = (broadcastId: number | null) =>
    broadcastId !== null &&
    (!live || live.some((broadcast) => broadcast.id === broadcastId));

  return (
    <section
      id="new"
      aria-labelledby="all-products"
      // 다른 화면에서 상단 메뉴로 올 때, 읽는 동안에도 그 구역까지 내려갈 만큼 길어야 한다.
      className={`mt-10 md:mt-14 ${products ? "" : "min-h-dvh"}`}
    >
      <h2
        id="all-products"
        className="mb-4 text-heading-20 font-bold md:text-heading-24"
      >
        새 상품
      </h2>
      {!products &&
        (error ? (
          <Notice onRetry={refetch}>{error.message}</Notice>
        ) : (
          <Notice>불러오는 중</Notice>
        ))}
      {products?.length === 0 && <Notice>아직 올라온 상품이 없어요.</Notice>}
      {products && products.length > 0 && (
        <ul className="grid grid-cols-2 gap-x-3 gap-y-8 md:grid-cols-3 md:gap-x-4 md:gap-y-10 lg:grid-cols-4">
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
    </section>
  );
}
