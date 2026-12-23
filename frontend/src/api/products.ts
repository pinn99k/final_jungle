import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { sampleDealPrice } from "./broadcasts";
import { ApiError, get } from "./client";
import { isSample } from "./isSample";
import type { Notice } from "./notices";
import { sampleNotices } from "./sampleNotices";
import { sampleProducts } from "./sampleShop";
import { sampleCompany } from "./sampleUser";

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
  /** 일반 재고. 방송의 한정 딜 수량과는 따로 센다. */
  stock?: number;
  /** 화장품 고시 정보 */
  notices?: Notice[];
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

export type NewProduct = Pick<
  Product,
  "name" | "category" | "listPrice" | "stock" | "notices"
>;

// 새로 등록한 상품과 바뀐 재고는 새로고침하면 처음으로 돌아간다.
let products: Product[] = sampleProducts.map((product) => ({
  ...product,
  notices: sampleNotices(product),
}));

// `npm run dev:sample`이면 백엔드 없이 예시 값을 쓴다. 배포 빌드에는 해당하지 않는다.
function getProduct(id: string): Promise<Product> {
  if (isSample) {
    const product = products.find((item) => String(item.id) === id);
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
  const found = products
    .filter(
      (product) =>
        includesWord(`${product.brand} ${product.name}`, q) &&
        (!category || product.category === category),
    )
    // 상세와 같은 가격으로 보이고 정렬되게 한다.
    .map((product) => ({
      ...product,
      price: sampleDealPrice(product.id) ?? product.price,
    }));
  if (sort === "default") return found;
  const direction = sort === "priceAsc" ? 1 : -1;
  return found.toSorted((a, b) => (a.price - b.price) * direction);
}

/** 로그인한 기업이 파는 상품. 새로 등록한 것이 위에 온다. */
export function useCompanyProducts() {
  return useQuery({
    queryKey: ["products", "company"],
    queryFn: () =>
      products
        .filter(({ brand }) => brand === sampleCompany)
        .toSorted((a, b) => b.id - a.id),
    enabled: isSample,
  });
}

export function useCreateProduct() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (product: NewProduct) => {
      const id = Math.max(...products.map((item) => item.id)) + 1;
      products = [
        ...products,
        { ...product, id, brand: sampleCompany, price: product.listPrice },
      ];
    },
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ["products"] }),
  });
}

/** 예시 주문이 재고를 바꾼다. 서버를 붙이면 서버가 하므로 지운다. */
export function changeSampleStock(id: number, change: number) {
  products = products.map((product) =>
    product.id === id && product.stock !== undefined
      ? { ...product, stock: product.stock + change }
      : product,
  );
}

export const includesWord = (text: string, word: string) =>
  text.toLowerCase().includes(word.trim().toLowerCase());
