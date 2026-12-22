import type { Product } from "../api/products";
import { won } from "./won";

type Props = { product: Product; dark?: boolean };

export function Price({ product, dark = false }: Props) {
  const rate = Math.round((1 - product.price / product.listPrice) * 100);
  return (
    <p className="flex flex-wrap items-baseline gap-x-2 font-bold tabular-nums">
      {rate > 0 && (
        <span className={dark ? "text-brand-400" : "text-brand-600"}>
          {rate}%
        </span>
      )}
      <span>{won(product.price)}</span>
      {rate > 0 && (
        <s
          className={`text-[13px] font-normal ${dark ? "text-dark-muted" : "text-gray-500"}`}
        >
          {won(product.listPrice)}
        </s>
      )}
    </p>
  );
}
