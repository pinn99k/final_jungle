import { useInfiniteQuery, useQuery } from "@tanstack/react-query";
import { useLocation, useSearchParams } from "react-router";
import { productKindsQuery, productsQuery } from "../api/queries";
import { Notice } from "../ui/parts";
import { SoonNote } from "../ui/Soon";
import { CATEGORIES } from "./categories";
import { ChoiceChips } from "./ChoiceChips";
import { useOnAir } from "./useOnAir";
import { ProductCard } from "./ProductCard";

const COUNT = 6;

/**
 * 인기 상품이 놓일 자리. 아직 주문 수로 줄 세운 목록을 주는 서버가 없어, 고른 카테고리에서 읽어 둔 상품의 맨 끝 여섯을
 * 예시로 놓는다. 아래 '새 상품'의 앞쪽과 겹치지 않게 하려고 끝에서 고른다.
 */
export function PopularProducts() {
  const { pathname } = useLocation();
  const isOnAir = useOnAir();
  const [params] = useSearchParams();
  const { data: kinds } = useQuery(productKindsQuery);
  // 상품이 있는 카테고리만 고르게 한다. 눌렀는데 비어 있으면 헛걸음이다.
  const names = CATEGORIES.map(([name]) => name).filter((name) =>
    kinds?.some(({ category }) => category === name),
  );
  const wanted = params.get("popular");
  const chosen = CATEGORIES.some(([name]) => name === wanted) ? wanted : null;
  const { data, error, refetch } = useInfiniteQuery(
    productsQuery({ category: chosen, kindId: null }),
  );
  const products = data?.pages[0].products.slice(-COUNT) ?? [];
  if (chosen === null && data && products.length < COUNT) return null;

  return (
    <section aria-labelledby="popular-products" className="mt-8 md:mt-10">
      <div className="home-ranking">
        <div className="flex items-baseline gap-3">
          <h2
            id="popular-products"
            className="text-heading-24 font-extrabold md:text-heading-28"
          >
            인기 상품
          </h2>
          <SoonNote feature="R-105" className="border-0! p-0!">
            예시 순위
            <span className="sr-only">
              {" "}
              · 주문이 쌓이면 판매량순으로 바뀌어요
            </span>
          </SoonNote>
        </div>
        <ChoiceChips
          label="인기 상품의 카테고리"
          inPlace
          choices={[null, ...names].map((name) => ({
            name: name ?? "전체",
            to:
              name === null
                ? pathname
                : `${pathname}?popular=${encodeURIComponent(name)}`,
            isCurrent: name === chosen,
          }))}
        />
      </div>
      <div className="min-h-64 md:min-h-72 xl:min-h-75">
        {error && !data && <Notice onRetry={refetch}>{error.message}</Notice>}
        {!data && !error && (
          <p
            role="status"
            className="py-12 text-center text-body-15 text-gray-500"
          >
            인기 상품을 불러오는 중이에요
          </p>
        )}
        {data && !products.length && (
          <Notice>이 카테고리에는 아직 상품이 없어요.</Notice>
        )}
        <ol className="-mx-4 flex snap-x snap-proximity scroll-px-4 gap-3 overflow-x-auto px-4 py-1 [scrollbar-width:none] md:mx-0 md:grid md:grid-cols-6 md:gap-4 md:px-0">
          {products.map((product, index) => (
            <li
              key={product.id}
              className="w-36 shrink-0 snap-start md:w-auto md:min-w-0"
            >
              <ProductCard
                product={product}
                onAir={isOnAir(product.broadcastId)}
                to={`/products/${product.id}`}
                seller={product.companyNickname}
                rank={index + 1}
              />
            </li>
          ))}
        </ol>
      </div>
    </section>
  );
}
