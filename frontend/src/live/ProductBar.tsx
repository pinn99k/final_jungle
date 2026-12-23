import { Link } from "react-router";
import type { Broadcast, BroadcastProduct } from "../api/broadcasts";
import { BuySheet } from "../components/BuySheet";
import { Price } from "../components/Price";
import { ProductImage } from "../components/ProductImage";
import type { LivePhase } from "./phase";

type Props = {
  broadcast: Broadcast;
  product: BroadcastProduct;
  phase: LivePhase;
  purchased: boolean;
};

export function ProductBar({ broadcast, product, phase, purchased }: Props) {
  const onAir = phase === "live" || phase === "lost";
  return (
    <section
      aria-label="소개 상품"
      className="flex items-center gap-3 bg-white p-4 text-gray-900"
    >
      <ProductImage product={product} className="size-14 lg:size-18" />
      <div className="flex min-w-0 flex-1 flex-col gap-1">
        <p className="truncate text-sm">{product.name}</p>
        <Price product={product} />
        {product.remaining !== null && (
          <p className="text-[13px] text-gray-500 tabular-nums">
            남은 수량 {product.remaining}개
          </p>
        )}
      </div>
      {onAir ? (
        <BuySheet
          product={product}
          remaining={product.remaining ?? product.stock}
          disabled={phase === "lost"}
          broadcast={{ id: broadcast.id, title: broadcast.title }}
          purchased={purchased}
        />
      ) : (
        <Link
          to={`/products/${product.id}`}
          className="flex min-h-11 shrink-0 items-center border border-gray-900 px-5 text-[15px] font-bold"
        >
          상품 보기
        </Link>
      )}
    </section>
  );
}
