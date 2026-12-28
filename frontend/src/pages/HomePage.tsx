import { LiveBroadcasts } from "../broadcast/LiveBroadcasts";
import { CategoryRow } from "../products/CategoryRow";
import { ProductList } from "../products/ProductList";
import { SearchResults } from "../search/SearchResults";
import { useSentence } from "../search/useSentence";
import { PAGE } from "../ui/parts";

/** 첫 화면. 찾은 문장은 주소에 담아, 방송을 보고 뒤로 와도 결과가 그대로 있다. */
export function HomePage() {
  const sentence = useSentence();

  if (sentence) {
    return (
      <div className={PAGE}>
        <SearchResults key={sentence} sentence={sentence} />
      </div>
    );
  }
  return (
    <>
      <h1 className="sr-only">SALGU 첫 화면</h1>
      <LiveBroadcasts />
      <div className={PAGE}>
        <CategoryRow />
        <section aria-labelledby="new-products" className="mt-10 md:mt-14">
          <h2
            id="new-products"
            className="mb-4 text-heading-20 font-bold md:text-heading-24"
          >
            새 상품
          </h2>
          <ProductList empty="아직 올라온 상품이 없어요." />
        </section>
      </div>
    </>
  );
}
