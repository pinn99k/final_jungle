import { useInfiniteQuery, useQuery } from "@tanstack/react-query";
import { useSearchParams } from "react-router";
import { productKindsQuery, productsQuery } from "../api/queries";
import { Notice } from "../ui/parts";
import { SoonNote } from "../ui/Soon";
import { CATEGORIES } from "./categories";
import { ChoiceChips } from "./ChoiceChips";
import { ProductCard } from "./ProductCard";

const COUNT = 6;

/**
 * 인기 상품이 놓일 자리. 아직 주문 수로 줄 세운 목록을 주는 서버가 없어, 고른 카테고리에서 읽어 둔 상품의 맨 끝 여섯을
 * 예시로 놓는다. 아래 '새 상품'의 앞쪽과 겹치지 않게 하려고 끝에서 고른다. 상품이 적거나 없어도 구역을 지우지 않는다.
 * 다 읽은 뒤에 지우면 '새 상품'이 위로 튄다.
 */
export function PopularProducts() {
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

  return (
    <section aria-labelledby="popular-products" className="mt-10 md:mt-14">
      <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
        <h2
          id="popular-products"
          className="text-heading-20 font-bold md:text-heading-24"
        >
          인기 상품
        </h2>
        <SoonNote feature="R-105" shown>
          예시 · 주문이 쌓이면 많이 팔린 순서로 바뀌어요
        </SoonNote>
      </div>
      <div className="mt-2 mb-3">
        <ChoiceChips
          label="인기 상품의 카테고리"
          inPlace
          choices={[null, ...names].map((name) => ({
            name: name ?? "전체",
            to: name === null ? "/" : `/?popular=${encodeURIComponent(name)}`,
            isCurrent: name === chosen,
          }))}
        />
      </div>
      <div className="min-h-64 md:min-h-72">
        {error && !data && <Notice onRetry={refetch}>{error.message}</Notice>}
        {data && products.length === 0 && (
          <Notice>상품이 올라오면 여기에 보여요.</Notice>
        )}
        <ol className="-mx-4 flex gap-3 overflow-x-auto px-4 [scrollbar-width:none] md:mx-0 md:grid md:grid-cols-6 md:gap-4 md:px-0">
          {products.map((product, index) => (
            <li key={product.id} className="w-36 shrink-0 md:w-auto">
              <ProductCard
                product={product}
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
