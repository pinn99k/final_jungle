import type { ReactNode } from "react";
import type { Product } from "../api/products";

// 실제 상품 사진 대신 쓰는 단순한 그림. 100x100 칸에 용기 모양만 그린다.
const shapes: Record<NonNullable<Product["shape"]>, ReactNode> = {
  bottle: (
    <>
      <rect x="40" y="18" width="20" height="14" className="fill-gray-900" />
      <rect x="32" y="32" width="36" height="50" className="fill-brand-400" />
      <rect x="38" y="48" width="24" height="16" className="fill-white" />
    </>
  ),
  dropper: (
    <>
      <rect x="45" y="12" width="10" height="16" className="fill-gray-400" />
      <rect x="40" y="28" width="20" height="8" className="fill-gray-900" />
      <rect x="34" y="36" width="32" height="46" className="fill-gray-300" />
      <rect x="34" y="56" width="32" height="26" className="fill-brand-400" />
    </>
  ),
  tube: (
    <>
      <path d="M36 16h28l-4 50H40z" className="fill-signal" />
      <rect x="40" y="66" width="20" height="16" className="fill-gray-900" />
      <rect x="44" y="30" width="12" height="18" className="fill-white" />
    </>
  ),
  jar: (
    <>
      <rect x="24" y="36" width="52" height="14" className="fill-gray-900" />
      <rect x="28" y="50" width="44" height="30" className="fill-brand-600" />
      <rect x="40" y="58" width="20" height="12" className="fill-white" />
    </>
  ),
};

type Props = { product?: Product; className: string };

// 이름이 늘 옆에 적혀 있어 화면 읽기 프로그램에는 숨긴다.
export function ProductImage({ product, className }: Props) {
  return (
    <svg
      viewBox="0 0 100 100"
      aria-hidden
      className={`shrink-0 bg-gray-100 ${className}`}
    >
      {product?.shape && shapes[product.shape]}
    </svg>
  );
}
