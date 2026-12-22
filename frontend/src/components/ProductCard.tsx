import { Link } from "react-router";
import type { Product } from "../api/products";
import { Price } from "./Price";
import { ProductImage } from "./ProductImage";

export function ProductCard({ product }: { product: Product }) {
  return (
    <Link to={`/products/${product.id}`} className="flex flex-col gap-1">
      <ProductImage product={product} className="mb-1 aspect-square w-full" />
      <p className="text-[13px] text-gray-500">{product.brand}</p>
      <p className="text-[15px]">{product.name}</p>
      <Price product={product} />
    </Link>
  );
}
