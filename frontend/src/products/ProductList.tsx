import { useInfiniteQuery } from "@tanstack/react-query";
import { productsQuery } from "../api/queries";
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

  return (
    <section aria-labelledby="all-products" className="mt-10 md:mt-16">
      <h2 id="all-products" className="mb-6 text-heading-24 font-bold">
        상품
      </h2>
      {!products &&
        (error ? (
          <Notice onRetry={refetch}>{error.message}</Notice>
        ) : (
          <Notice>불러오는 중</Notice>
        ))}
      {products?.length === 0 && <Notice>아직 올라온 상품이 없어요.</Notice>}
      {products && products.length > 0 && (
        <ul className="grid grid-cols-2 gap-x-4 gap-y-8 md:grid-cols-3 md:gap-x-5 lg:grid-cols-5">
          {products.map((product) => (
            <li key={product.id}>
              <ProductCard
                product={product}
                onAir={product.onAir}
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
