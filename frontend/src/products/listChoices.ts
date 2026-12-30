import type { ProductFilter, ProductSort } from "../api/products";

/** 고르지 않으면 맨 앞의 것이다. 이름은 임시다. */
export const SORTS: [ProductSort, string][] = [
  ["NEWEST", "최신순"],
  ["TRENDING", "뜨는 상품"],
  ["POPULAR", "전체 인기"],
  ["PRICE_LOW", "낮은 가격순"],
  ["PRICE_HIGH", "높은 가격순"],
];

/** 양쪽 끝도 들어간다. 정하지 않은 쪽은 undefined다. */
export type PriceRange = Pick<ProductFilter, "minPrice" | "maxPrice">;

/** 눌러서 고르는 구간. 숫자는 임시다. */
export const PRICE_RANGES: [string, PriceRange][] = [
  ["1만원 이하", { maxPrice: 10_000 }],
  ["1만~3만원", { minPrice: 10_000, maxPrice: 30_000 }],
  ["3만~5만원", { minPrice: 30_000, maxPrice: 50_000 }],
  ["5만~10만원", { minPrice: 50_000, maxPrice: 100_000 }],
  ["10만원 이상", { minPrice: 100_000 }],
];

/** 서버가 받는 가장 큰 가격. */
const MOST = 2_147_483_647;
const NAMES = ["sort", "minPrice", "maxPrice"];

/** 손님이 적은 가격. "3만"이나 빈칸처럼 숫자로 읽을 수 없으면 undefined다. */
export function readPrice(written: string | null) {
  const digits = (written ?? "").replace(/[,\s원]/g, "");
  if (!/^\d+$/.test(digits)) return undefined;
  const price = Number(digits);
  return price > 0 && price <= MOST ? price : undefined;
}

/** 주소에 담긴 순서와 가격. 손으로 고친 주소의 모르는 값은 고르지 않은 것으로 본다. */
export function readChoices(params: URLSearchParams) {
  const sort = SORTS.find(([name]) => name === params.get("sort"))?.[0];
  return {
    // 처음 순서는 적지 않는다. 고르지 않은 목록과 같은 것을 두 번 읽지 않는다.
    sort: sort === SORTS[0][0] ? undefined : sort,
    minPrice: readPrice(params.get("minPrice")),
    maxPrice: readPrice(params.get("maxPrice")),
  };
}

/** 고른 것을 주소에 담는다. undefined는 지운다. 나머지(종류)는 그대로 둔다. */
export function withChoices(
  params: URLSearchParams,
  chosen: Partial<Pick<ProductFilter, "sort"> & PriceRange>,
) {
  const next = new URLSearchParams(params);
  Object.entries(chosen).forEach(([name, value]) =>
    value === undefined || value === SORTS[0][0]
      ? next.delete(name)
      : next.set(name, String(value)),
  );
  return next;
}

/** 종류를 바꿔도 이어 갈 것. 순서와 가격만 남긴다. */
export const carried = (params: URLSearchParams) =>
  new URLSearchParams([...params].filter(([name]) => NAMES.includes(name)));

/** 걸린 가격의 이름. 눌러서 고른 구간이면 그 이름 그대로다. */
export function rangeName({ minPrice, maxPrice }: PriceRange) {
  const known = PRICE_RANGES.find(
    ([, range]) => range.minPrice === minPrice && range.maxPrice === maxPrice,
  );
  if (known) return known[0];
  const [least, most] = [minPrice, maxPrice].map((price) =>
    price?.toLocaleString("ko-KR"),
  );
  if (!least) return `${most}원 이하`;
  return most ? `${least}~${most}원` : `${least}원 이상`;
}
