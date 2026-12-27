import { LiveBroadcasts } from "../broadcast/LiveBroadcasts";
import { PopularProducts } from "../products/PopularProducts";
import { ProductList } from "../products/ProductList";
import { SearchResults } from "../search/SearchResults";
import { useSentence } from "../search/useSentence";

/** 첫 화면. 찾은 문장은 주소에 담아, 방송을 보고 뒤로 와도 결과가 그대로 있다. */
export function HomePage() {
  const sentence = useSentence();

  if (sentence) return <SearchResults key={sentence} sentence={sentence} />;
  return (
    <>
      <h1 className="sr-only">SALGU 첫 화면</h1>
      <LiveBroadcasts />
      <PopularProducts />
      <ProductList />
    </>
  );
}
