import { Link } from "react-router";
import { LiveBroadcasts } from "../broadcast/LiveBroadcasts";
import { CategoryRow } from "../products/CategoryRow";
import { PopularProducts } from "../products/PopularProducts";
import { ProductList } from "../products/ProductList";
import { SearchResults } from "../search/SearchResults";
import { useSentence } from "../search/useSentence";
import { AiIcon, NextIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";

/** 첫 화면. 찾은 문장은 주소에 담아, 방송을 보고 뒤로 와도 결과가 그대로 있다. */
export function HomePage() {
  const sentence = useSentence();

  if (sentence) return <SearchResults key={sentence} sentence={sentence} />;
  return (
    <>
      <h1 className="sr-only">SALGU 첫 화면</h1>
      <LiveBroadcasts />
      <Link
        to="/labs"
        className={`mt-4 flex min-h-14 items-center gap-2 rounded-lg bg-gray-50 px-4 py-2 hover:bg-gray-100 ${FOCUS}`}
      >
        <AiIcon className="size-5" />
        <span className="shrink-0 text-body-15 font-bold">실험실</span>
        <span className="text-body-14 break-keep text-gray-500">
          AI 타임라인 체험
        </span>
        <NextIcon className="ml-auto size-5" />
      </Link>
      <CategoryRow />
      <PopularProducts />
      <section aria-labelledby="new-products" className="mt-10 md:mt-14">
        <h2
          id="new-products"
          className="mb-4 text-heading-20 font-bold md:text-heading-24"
        >
          새 상품
        </h2>
        <ProductList empty="아직 올라온 상품이 없어요." />
      </section>
    </>
  );
}
