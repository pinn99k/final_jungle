import { useState } from "react";
import { Link } from "react-router";
import { isSample } from "../api/isSample";
import type { Product } from "../api/products";
import { sampleOrder } from "../api/sampleShop";
import { Button } from "../components/Button";
import { ConfirmDialog } from "../components/ConfirmDialog";
import { Placeholder } from "../components/Placeholder";
import { ProductImage } from "../components/ProductImage";
import { won } from "../components/won";

export type Order = {
  number: string;
  status: keyof typeof statusLabels;
  product: Product;
  quantity: number;
  broadcastTitle: string;
  corrections: { id: string; message: string }[];
};

// 주문 상태 3개는 ADR-0016을 따른다.
const statusLabels = {
  PENDING_PAYMENT: "결제 확인 중",
  PAID: "결제 완료",
  CANCELLED: "주문 취소됨",
};

// 주문 조회·취소 API(#97)를 붙이기 전에는 예시 실행에서만 내용이 보인다.
export function OrderPage() {
  const [order, setOrder] = useState(sampleOrder);
  if (!isSample) return <Placeholder title="주문 상세" />;
  return (
    <OrderDetail
      order={order}
      onCancel={() => setOrder({ ...order, status: "CANCELLED" })}
    />
  );
}

type Props = { order: Order; onCancel: () => void };

function OrderDetail({ order, onCancel }: Props) {
  const { product, quantity, corrections } = order;
  return (
    <article className="mx-auto flex max-w-[800px] flex-col gap-8 p-4 lg:py-16">
      <header className="flex flex-col gap-1">
        <h1 className="text-2xl font-bold">주문 상세</h1>
        <p className="text-sm text-gray-500 tabular-nums">{order.number}</p>
      </header>

      <section className="flex flex-col gap-4 border border-gray-200 p-5">
        <p role="status" className="font-bold text-brand-600">
          {statusLabels[order.status]}
        </p>
        <div className="flex items-center gap-4">
          <ProductImage product={product} className="size-16" />
          <div className="flex min-w-0 flex-1 flex-col gap-1">
            <Link
              to={`/products/${product.id}`}
              className="flex min-h-11 items-center font-medium"
            >
              {product.name}
            </Link>
            <p className="text-[13px] text-gray-500">
              {order.broadcastTitle} 방송에서 구매
            </p>
          </div>
        </div>
        <dl className="grid grid-cols-[1fr_auto] gap-2 border-t border-gray-200 pt-4 text-sm">
          <dt className="text-gray-500">수량</dt>
          <dd className="text-right tabular-nums">{quantity}개</dd>
          <dt className="text-gray-500">결제 금액 (모의 결제)</dt>
          <dd className="text-right font-bold tabular-nums">
            {won(product.price * quantity)}
          </dd>
        </dl>
        {order.status !== "CANCELLED" && (
          <ConfirmDialog
            trigger={
              <Button variant="secondary" className="self-end">
                주문 취소
              </Button>
            }
            title="주문을 취소할까요?"
            description="취소하면 되돌릴 수 없어요. 다시 사려면 새로 주문해야 해요."
            confirmLabel="주문 취소"
            onConfirm={onCancel}
          />
        )}
      </section>

      <section className="flex flex-col gap-4">
        <h2 className="text-xl font-bold">정정 기록</h2>
        {corrections.length > 0 ? (
          <ul className="flex flex-col gap-2">
            {corrections.map((correction) => (
              <li key={correction.id} className="bg-gray-100 p-4 text-sm">
                {correction.message}
              </li>
            ))}
          </ul>
        ) : (
          <p className="text-sm text-gray-500">
            이 상품에 대한 정정 안내가 없어요.
          </p>
        )}
      </section>
    </article>
  );
}
