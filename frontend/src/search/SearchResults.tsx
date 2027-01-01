import { useSearchParams } from "react-router";
import { ChoiceChips } from "../products/ChoiceChips";
import { FoundBroadcasts, FoundHosts } from "./FoundBroadcasts";
import { FoundProducts } from "./FoundProducts";
import { Narrow } from "./Narrow";
import { readMore } from "./searchPath";

import "./search.css";

const TABS = [
  ["all", "전체"],
  ["broadcasts", "방송"],
  ["products", "상품"],
  ["hosts", "쇼호스트"],
];

/** 찾은 결과. 더한 말, 보는 종류, 순서와 가격을 모두 주소에 담아, 상품을 보고 뒤로 와도 그대로 있다. */
export function SearchResults({ sentence }: { sentence: string }) {
  const [params] = useSearchParams();
  const said = { sentence, more: readMore(params) };
  const tab =
    TABS.find(([name]) => name === params.get("tab"))?.[0] ?? TABS[0][0];

  return (
    <div className="search-page">
      <div className="page-heading">
        <h1 className="break-keep wrap-anywhere">
          <span>{sentence}</span> 검색 결과
        </h1>
      </div>
      <Narrow more={said.more} />
      <div className="catalog-choices">
        <ChoiceChips
          label="종류별로 보기"
          inPlace
          choices={TABS.map(([value, name]) => ({
            name,
            to: `/?${withTab(params, value)}`,
            isCurrent: value === tab,
          }))}
        />
      </div>
      {tab === "broadcasts" && <FoundBroadcasts said={said} />}
      {tab === "hosts" && <FoundHosts said={said} />}
      {(tab === "all" || tab === "products") && (
        <FoundProducts said={said} onlyProducts={tab === "products"} />
      )}
    </div>
  );
}

function withTab(params: URLSearchParams, tab: string) {
  const next = new URLSearchParams(params);
  if (tab === TABS[0][0]) next.delete("tab");
  else next.set("tab", tab);
  return next;
}
