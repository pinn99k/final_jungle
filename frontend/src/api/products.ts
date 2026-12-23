import { useQuery } from "@tanstack/react-query";
import { ApiError, get } from "./client";
import { isSample } from "./isSample";
import { sampleProducts } from "./sampleShop";

export type Product = {
  id: number;
  brand: string;
  name: string;
  price: number;
  listPrice: number;
  /** 예시 상품 그림의 용기 모양 */
  shape?: "bottle" | "dropper" | "tube" | "jar";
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
