import type { Product } from "../api/products";

const won = (value: number) => `${value.toLocaleString("ko-KR")}원`;

export function Price({ product }: { product: Product }) {
  const rate = Math.round((1 - product.price / product.listPrice) * 100);
  return (
    <p className="flex items-baseline gap-2 font-bold tabular-nums">
      {rate > 0 && <span className="text-brand-600">{rate}%</span>}
      <span>{won(product.price)}</span>
      {rate > 0 && (
        <s className="text-[13px] font-normal text-gray-500">
          {won(product.listPrice)}
        </s>
      )}
    </p>
  );
}
