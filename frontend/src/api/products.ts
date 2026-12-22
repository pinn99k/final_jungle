import { useQuery } from "@tanstack/react-query";
import { ApiError, get } from "./client";
import { isSample } from "./isSample";
import { sampleProducts } from "./sampleShop";

export const categories = [
  "토너·패드",
  "세럼·앰플",
  "크림",
  "선케어",
  "클렌징",
  "마스크팩",
  "메이크업",
] as const;

export type Product = {
  id: number;
  brand: string;
  name: string;
  price: number;
  listPrice: number;
  category?: (typeof categories)[number];
  /** 예시 상품 그림의 용기 모양 */
  shape?: "bottle" | "dropper" | "tube" | "jar";
};

export const productSorts = {
  default: "기본 순서",
  priceAsc: "낮은 가격순",
  priceDesc: "높은 가격순",
};

export type ProductFilter = {
  q: string;
  /** 비어 있으면 전체 */
  category: string;
  sort: keyof typeof productSorts;
};

// `npm run dev:sample`이면 백엔드 없이 예시 값을 쓴다. 배포 빌드에는 해당하지 않는다.
function getProduct(id: string): Promise<Product> {
  if (isSample) {
    const product = sampleProducts.find((item) => String(item.id) === id);
    return product
      ? Promise.resolve(product)
      : Promise.reject(new ApiError("NOT_FOUND", "없는 상품이에요."));
  }
  return get<Product>(`/products/${encodeURIComponent(id)}`);
}

export function useProduct(id: string) {
  return useQuery({
    queryKey: ["products", id],
    queryFn: () => getProduct(id),
  });
}

// 목록 API(#96)를 붙일 때는 findSampleProducts 자리를 서버 호출로 바꾼다.
export function useProducts(filter: ProductFilter) {
  return useQuery({
    queryKey: ["products", "list", filter],
    queryFn: () => findSampleProducts(filter),
    enabled: isSample,
  });
}

function findSampleProducts({ q, category, sort }: ProductFilter) {
  const found = sampleProducts.filter(
    (product) =>
      includesWord(`${product.brand} ${product.name}`, q) &&
      (!category || product.category === category),
  );
  if (sort === "default") return found;
  const direction = sort === "priceAsc" ? 1 : -1;
  return found.toSorted((a, b) => (a.price - b.price) * direction);
}

export const includesWord = (text: string, word: string) =>
  text.toLowerCase().includes(word.trim().toLowerCase());
