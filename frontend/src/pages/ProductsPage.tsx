import { Search } from "lucide-react";
import { useSearchParams } from "react-router";
import { useBroadcasts } from "../api/broadcasts";
import { liveProducts } from "../api/deals";
import { isSample } from "../api/isSample";
import {
  categoryOptions,
  includesWord,
  type ProductFilter,
  productSorts,
  useProducts,
} from "../api/products";
import { BroadcastCard } from "../components/BroadcastCard";
import { CardGrid } from "../components/CardGrid";
import { FilterButtons } from "../components/FilterButtons";
import { ProductCard } from "../components/ProductCard";

const filters = [{ value: "", label: "전체" }, ...categoryOptions];

const isSort = (value: string): value is ProductFilter["sort"] =>
  Object.hasOwn(productSorts, value);

// 조건은 주소에 둔다. 뒤로 가기와 주소 공유가 그대로 된다.
export function ProductsPage() {
  const [params, setParams] = useSearchParams();
  const q = params.get("q") ?? "";
  const category = params.get("category") ?? "";
  const sort = params.get("sort") ?? "default";
  const liveOnly = params.has("live");

  const { data: broadcasts = [] } = useBroadcasts();
  const { data: found = [] } = useProducts({
    q,
    category,
    sort: isSort(sort) ? sort : "default",
  });
  const liveIds = new Set(liveProducts(broadcasts).map(({ id }) => id));
  const products = liveOnly ? found.filter(({ id }) => liveIds.has(id)) : found;
  const matched = broadcasts.filter(
    ({ status, title, company }) =>
      status !== "ENDED" && includesWord(`${title} ${company}`, q),
  );

  // 빈 값은 주소에서 지운다.
  function change(name: string, value: string) {
    setParams((prev) => {
      if (value) prev.set(name, value);
      else prev.delete(name);
      return prev;
    });
  }

  return (
    <div className="flex flex-col gap-8 p-4 lg:py-12">
      <header className="flex flex-col gap-4 lg:flex-row lg:items-center lg:justify-between">
        <h1 className="text-2xl font-bold break-words">
          {q ? `'${q}' 검색 결과` : "전체 상품"}
        </h1>
        <SearchForm q={q} onSearch={(word) => change("q", word)} />
      </header>

      {q && matched.length > 0 && (
        <CardGrid title={`방송 ${matched.length}`} empty="" dense>
          {matched.map((broadcast) => (
            <BroadcastCard key={broadcast.id} broadcast={broadcast} />
          ))}
        </CardGrid>
      )}

      <div className="flex flex-col gap-3">
        <FilterButtons
          label="종류"
          options={filters}
          value={category}
          onChange={(value) => change("category", value)}
        />
        <div className="flex flex-wrap items-center justify-between gap-x-4 border-b border-gray-200">
          <label className="flex min-h-11 items-center gap-2 text-sm">
            <input
              type="checkbox"
              checked={liveOnly}
              onChange={(event) =>
                change("live", event.target.checked ? "1" : "")
              }
              className="size-4 accent-brand-600"
            />
            지금 방송 중인 상품만
          </label>
          <select
            aria-label="정렬"
            value={sort}
            onChange={(event) =>
              change(
                "sort",
                event.target.value === "default" ? "" : event.target.value,
              )
            }
            className="min-h-11 bg-white text-sm font-bold"
          >
            {Object.entries(productSorts).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
        </div>
      </div>

      <CardGrid
        title={`상품 ${products.length}`}
        empty={
          isSample
            ? "조건에 맞는 상품이 없어요. 검색어나 종류를 바꿔 보세요."
            : "상품 목록은 준비 중이에요."
        }
      >
        {products.map((product) => (
          <ProductCard
            key={product.id}
            product={product}
            live={liveIds.has(product.id)}
          />
        ))}
      </CardGrid>
    </div>
  );
}

type SearchProps = { q: string; onSearch: (word: string) => void };

function SearchForm({ q, onSearch }: SearchProps) {
  return (
    <form
      role="search"
      onSubmit={(event) => {
        event.preventDefault();
        const word = new FormData(event.currentTarget).get("q");
        onSearch(String(word).trim());
      }}
      className="flex border-b border-gray-900 lg:w-80"
    >
      <input
        key={q}
        name="q"
        type="search"
        aria-label="상품과 방송 검색"
        placeholder="브랜드, 상품, 방송"
        defaultValue={q}
        className="min-h-11 min-w-0 flex-1 text-base"
      />
      <button
        type="submit"
        aria-label="검색"
        className="flex size-11 items-center justify-center"
      >
        <Search size={18} strokeWidth={1.5} aria-hidden />
      </button>
    </form>
  );
}
