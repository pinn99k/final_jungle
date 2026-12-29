import { Link } from "react-router";
import { LiveBroadcasts } from "../broadcast/LiveBroadcasts";
import { CategoryRow } from "../products/CategoryRow";
import { PopularProducts } from "../products/PopularProducts";
import { ProductList } from "../products/ProductList";
import { SearchResults } from "../search/SearchResults";
import { useSentence } from "../search/useSentence";
import { NextIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import scientist from "./scientist.webp";
import "./labs.css";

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
        className={`labs-link group relative isolate mt-4 flex min-h-15 items-center gap-2 overflow-hidden rounded-2xl pl-2 pr-3 md:mt-5 md:min-h-18 md:gap-4 md:px-5 ${FOCUS}`}
      >
        <img
          src={scientist}
          width="520"
          height="416"
          alt=""
          className="w-16 shrink-0 md:w-22 motion-safe:transition-transform motion-safe:duration-300 motion-safe:group-hover:-rotate-6 motion-safe:group-hover:scale-105"
        />
        <b className="text-title-16 font-extrabold text-brand-600 md:text-heading-20">
          실험실
        </b>
        <span className="h-4 w-px bg-brand-600/25" aria-hidden="true" />
        <span className="text-body-14 font-bold break-keep md:text-title-16">
          AI 타임라인 체험
        </span>
        <span className="hidden flex-1 text-body-14 font-medium lg:block">
          궁금한 상품 설명부터 골라 보세요
        </span>
        <span className="ml-auto grid size-8 shrink-0 place-items-center rounded-full bg-white/90 text-brand-600 group-hover:bg-brand-600 group-hover:text-white motion-safe:transition-colors md:size-10">
          <NextIcon className="size-4.5" />
        </span>
      </Link>
      <CategoryRow />
      <PopularProducts />
      <section aria-labelledby="new-products" className="mt-10 md:mt-14">
        <h2
          id="new-products"
          className="mb-4 text-heading-24 font-extrabold md:text-heading-28"
        >
          새 상품
        </h2>
        <ProductList empty="아직 올라온 상품이 없어요." />
      </section>
    </>
  );
}
