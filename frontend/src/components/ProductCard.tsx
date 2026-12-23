import { Link } from "react-router";
import type { Product } from "../api/products";
import { LiveBadge } from "./LiveBadge";
import { Price } from "./Price";
import { ProductImage } from "./ProductImage";

type Props = {
  product: Product;
  /** 지금 방송에서 파는 상품이면 배지를 붙인다. */
  live?: boolean;
};

export function ProductCard({ product, live = false }: Props) {
  return (
    <Link to={`/products/${product.id}`} className="flex flex-col gap-1">
      <div className="relative mb-1">
        <ProductImage product={product} className="aspect-square w-full" />
        {live && (
          <div className="absolute top-2 left-2">
            <LiveBadge />
          </div>
        )}
      </div>
      <p className="text-[13px] text-gray-500">{product.brand}</p>
      <p className="text-[15px]">{product.name}</p>
      <Price product={product} />
    </Link>
  );
}
