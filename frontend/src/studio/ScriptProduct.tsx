import type { ReactNode } from "react";

/** 대본과 질문에 붙이는 상품. 방송이 읽어 준 상품 가운데 하나다. */
export type ScriptProduct = {
  id: number;
  name: string;
  imageUrl: string;
  price: number;
};

/** 어느 상품의 이야기인지 알려 주는 작은 사진. 상품이 없으면 그 자리에 글자를 넣는다. */
export function ScriptProductMark({
  product,
  children,
}: {
  product?: ScriptProduct;
  children: ReactNode;
}) {
  if (product) {
    return (
      <img
        src={product.imageUrl}
        alt={product.name}
        className="size-10 shrink-0 rounded-lg bg-gray-100 object-cover"
      />
    );
  }
  return (
    <span className="grid size-10 shrink-0 place-items-center rounded-lg bg-brand-50 text-caption-12 font-bold text-brand-600">
      {children}
    </span>
  );
}
