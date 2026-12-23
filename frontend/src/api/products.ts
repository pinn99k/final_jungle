import { useMutation, useQuery } from "@tanstack/react-query";
import { sampleDealPrice } from "./broadcasts";
import { get } from "./client";
import { isSample } from "./isSample";
import type { Notice } from "./notices";
import { sampleNotices } from "./sampleNotices";
import { sampleProducts } from "./sampleShop";
import { findById, nextId, updateById } from "./sampleStore";
import { sampleCompany } from "./sampleUser";
import { useRefresh } from "./useRefresh";

export const categories = [
  "토너·패드",
  "세럼·앰플",
  "크림",
  "선케어",
  "클렌징",
  "마스크팩",
  "메이크업",
] as const;

/** 종류를 고르는 버튼과 목록에 쓴다. */
export const categoryOptions = categories.map((name) => ({
  value: name,
  label: name,
}));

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
let products: Product[] = isSample
  ? sampleProducts.map((item) => ({ ...item, notices: sampleNotices(item) }))
  : [];

export function useProduct(id: string) {
  return useQuery({
    queryKey: ["products", id],
    queryFn: () =>
      isSample
        ? findById(products, id, "없는 상품이에요.")
        : get<Product>(`/products/${encodeURIComponent(id)}`),
  });
}

const noFilter: ProductFilter = { q: "", category: "", sort: "default" };

// 목록 API(#96)를 붙일 때는 findSampleProducts 자리를 서버 호출로 바꾼다.
export function useProducts(filter = noFilter) {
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
  const refresh = useRefresh("products");
  return useMutation({
    mutationFn: async (product: NewProduct) => {
      const id = nextId(products);
      products = [
        ...products,
        { ...product, id, brand: sampleCompany, price: product.listPrice },
      ];
    },
    onSuccess: refresh,
  });
}

/** 예시 주문이 재고를 바꾼다. 서버를 붙이면 서버가 하므로 지운다. */
export function changeSampleStock(id: number, change: number) {
  products = updateById(products, id, ({ stock }) =>
    stock === undefined ? {} : { stock: stock + change },
  );
}

export const includesWord = (text: string, word: string) =>
  text.toLowerCase().includes(word.trim().toLowerCase());
