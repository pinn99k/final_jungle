import type { MyProduct } from "../api/products";

/** 앞 화면에서 고른 상품을 주소에 실어 보낸다. */
export const withProducts = (path: string, ids: number[]) =>
  `${path}?${new URLSearchParams(ids.map((id) => ["product", String(id)]))}`;

/** 주소에 실려 온 상품. 내 상품이 아닌 번호와 겹친 번호는 버린다. */
export const pickedFrom = (
  params: URLSearchParams,
  products: Pick<MyProduct, "id">[],
) =>
  [...new Set(params.getAll("product").map(Number))].filter((id) =>
    products.some((product) => product.id === id),
  );
