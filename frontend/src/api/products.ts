import { get, post, postFiles } from "./client";

/** 누구나 둘러보는 목록의 상품 하나. */
export type ProductSummary = {
  id: number;
  name: string;
  imageUrl: string;
  price: number;
  /** 상품을 파는 기업. */
  companyNickname: string;
  soldOut: boolean;
  /** 이 상품이 나오는 방송 중인 방송. 없으면 null. */
  broadcastId: number | null;
};

/** nextBefore는 이어서 읽을 때 보낼 번호. 더 없으면 null. */
export type ProductPage = {
  products: ProductSummary[];
  nextBefore: number | null;
};

/** 고르지 않은 것은 null. */
export type ProductFilter = { category: string | null; kindId: number | null };

/** 최근에 올린 상품부터. before를 주면 그 번호보다 먼저 올린 것부터 온다. */
export function fetchProducts(filter: ProductFilter, before: number | null) {
  const params = new URLSearchParams();
  Object.entries({ ...filter, before }).forEach(
    ([name, value]) => value !== null && params.set(name, String(value)),
  );
  return get<ProductPage>(`/products?${params}`);
}

/** 상품이 하나라도 있는 종류. domain은 '패션' 안의 의류, 신발처럼 카테고리보다 잘게 나눈 이름이다. */
export type ProductKind = {
  id: number;
  category: string;
  domain: string;
  name: string;
};

export const fetchProductKinds = () => get<ProductKind[]>("/products/kinds");

/** 상품 상세. 소재, 관리 방법, 사이즈표는 기업이 적지 않았으면 null. */
export type ProductDetail = Omit<ProductSummary, "broadcastId"> & {
  material: string | null;
  care: string | null;
  sizeGuide: string | null;
  /** 이 상품이 나오는 방송 중인 방송. */
  broadcasts: { id: number; title: string; hostNickname: string }[];
  /** 색과 크기를 만들기 전에는 상품마다 하나뿐이다. */
  options: { id: number; stock: number }[];
};

export const fetchProduct = (id: number) =>
  get<ProductDetail>(`/products/${id}`);

/** 내가 올린 상품 하나. */
export type MyProduct = {
  id: number;
  name: string;
  imageUrl: string;
  price: number;
  stock: number;
};

export const fetchMyProducts = () => get<MyProduct[]>("/products/mine");

export type NewProduct = {
  name: string;
  price: number;
  stock: number;
  material: string;
  care: string;
  sizeGuide: string;
  /** 목록에 없으면 null. */
  kindId: number | null;
  color: string | null;
  tags: string[];
};

/** 상품을 올릴 때 고르는 목록. */
export type ProductChoices = {
  kinds: { id: number; domain: string; name: string }[];
  colors: string[];
};

export const fetchProductChoices = () =>
  get<ProductChoices>("/products/choices");

/** 태그를 추천받으려고 보내는, 지금까지 적은 것. */
export type ProductText = Pick<
  NewProduct,
  "name" | "material" | "sizeGuide" | "kindId" | "tags"
>;

/** evidence는 상품 글에서 근거가 된 부분. 근거 없이 짐작한 것이면 null이다. */
export type TagSuggestion = { tag: string; evidence: string | null };

export type TagSuggestions = {
  tags: TagSuggestion[];
  /** 이름이 고른 종류와 다르게 읽힐 때 그 종류. */
  kindInName: string | null;
};

/** 저장하는 것이 없어 몇 번 불러도 된다. */
export const suggestTags = (product: ProductText) =>
  post<TagSuggestions>("/products/tag-suggestions", product);

/** image는 1MB가 넘지 않는 JPEG이다. */
export function addProduct(product: NewProduct, image: Blob) {
  const parts = new FormData();
  parts.append(
    "product",
    new Blob([JSON.stringify(product)], { type: "application/json" }),
  );
  parts.append("image", image, "photo.jpg");
  return postFiles<MyProduct>("/products", parts);
}
