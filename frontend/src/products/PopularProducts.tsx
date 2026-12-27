import { useInfiniteQuery } from "@tanstack/react-query";
import { productsQuery } from "../api/queries";
import { SoonNote } from "../ui/Soon";
import { ProductCard } from "./ProductCard";

const COUNT = 6;

/**
 * 인기 상품이 놓일 자리. 아직 주문 수로 줄 세운 목록을 주는 서버가 없어, 읽어 둔 상품의 맨 끝 여섯을 예시로 놓는다. 아래
 * '새 상품'의 앞쪽과 겹치지 않게 하려고 끝에서 고른다.
 */
export function PopularProducts() {
  const { data } = useInfiniteQuery(productsQuery);
  const products = data?.pages[0].products.slice(-COUNT) ?? [];
  if (data && products.length < COUNT) return null;

  return (
    <section
      id="popular"
      aria-labelledby="popular-products"
      className="mt-10 md:mt-14"
    >
      <div className="mb-4 flex flex-wrap items-center gap-x-3 gap-y-1">
        <h2
          id="popular-products"
          className="text-heading-20 font-bold md:text-heading-24"
        >
          인기 상품
        </h2>
        <SoonNote feature="R-105">
          예시 · 주문이 쌓이면 많이 팔린 순서로 바뀌어요
        </SoonNote>
      </div>
      <ol className="-mx-4 flex min-h-64 gap-3 overflow-x-auto px-4 [scrollbar-width:none] md:mx-0 md:grid md:min-h-72 md:grid-cols-6 md:gap-4 md:px-0">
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
    </section>
  );
}
