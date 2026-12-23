import type { Broadcast } from "../api/broadcasts";
import { Price } from "../components/Price";
import { ProductImage } from "../components/ProductImage";

type Props = {
  broadcast: Broadcast;
  /** 없으면 바꾸기 버튼을 끈다. */
  onFeature?: (productId: number) => void;
};

// 쇼호스트가 지금 소개할 상품을 고르는 목록
export function ProductQueue({ broadcast, onFeature }: Props) {
  return (
    <ul className="flex flex-col gap-2">
      {broadcast.products.map((product) => {
        const featured = product.id === broadcast.featuredProductId;
        return (
          <li
            key={product.id}
            aria-current={featured}
            className={`flex items-center gap-4 border p-4 ${featured ? "border-brand-400" : "border-dark-line"}`}
          >
            <ProductImage product={product} className="size-14" />
            <div className="flex min-w-0 flex-1 flex-col gap-1">
              <p className="text-[13px] text-dark-muted">{product.brand}</p>
              <p className="truncate text-sm">{product.name}</p>
              <div className="flex flex-wrap items-baseline gap-x-3">
                <Price product={product} dark />
                {product.remaining !== null && (
                  <p className="text-[13px] text-dark-muted tabular-nums">
                    남은 수량 {product.remaining}개
                  </p>
                )}
              </div>
            </div>
            {featured ? (
              <p className="flex min-h-11 shrink-0 items-center px-4 text-sm font-bold text-brand-400">
                소개 중
              </p>
            ) : (
              <button
                type="button"
                disabled={!onFeature}
                onClick={() => onFeature?.(product.id)}
                className="min-h-11 shrink-0 border border-dark-line px-4 text-sm font-bold disabled:opacity-40"
              >
                소개하기
              </button>
            )}
          </li>
        );
      })}
    </ul>
  );
}
