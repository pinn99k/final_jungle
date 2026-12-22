import { useQuery } from "@tanstack/react-query";
import { get } from "./client";
import { sampleProduct } from "./sample";

export type Product = {
  id: number;
  brand: string;
  name: string;
  price: number;
  listPrice: number;
};

// `npm run dev:sample`이면 백엔드 없이 예시 값을 쓴다. 배포 빌드에는 해당하지 않는다.
function getProduct(id: string): Promise<Product> {
  if (import.meta.env.MODE === "sample") return Promise.resolve(sampleProduct);
  return get<Product>(`/products/${encodeURIComponent(id)}`);
}

export function useProduct(id: string, enabled = true) {
  return useQuery({
    queryKey: ["products", id],
    queryFn: () => getProduct(id),
    enabled,
  });
}
