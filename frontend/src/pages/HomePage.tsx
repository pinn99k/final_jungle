import { useSearchParams } from "react-router";
import { LONGEST_SENTENCE } from "../api/search";
import { LiveBroadcasts } from "../broadcast/LiveBroadcasts";
import { ProductList } from "../products/ProductList";
import { SearchBox } from "../search/SearchBox";
import { SearchResults } from "../search/SearchResults";

/** 첫 화면. 찾은 문장은 주소에 담아, 방송을 보고 뒤로 와도 결과가 그대로 있다. */
export function HomePage() {
  const [params] = useSearchParams();
  const sentence = (params.get("q") ?? "").trim().slice(0, LONGEST_SENTENCE);

  return (
    <>
      <SearchBox sentence={sentence} />
      {sentence ? (
        <SearchResults key={sentence} sentence={sentence} />
      ) : (
        <>
          <LiveBroadcasts />
          <ProductList />
        </>
      )}
    </>
  );
}
