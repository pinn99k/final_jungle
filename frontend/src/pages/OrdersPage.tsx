import { Link } from "react-router";
import { type Order, useOrders } from "../api/orders";
import { ProductImage } from "../components/ProductImage";
import { dateTime } from "../components/dateTime";
import { orderStatusLabels } from "../components/orderStatus";
import { won } from "../components/won";
import { isSample } from "../api/isSample";

export function OrdersPage() {
  const { data: orders = [] } = useOrders();
  return (
    <section className="mx-auto flex max-w-[800px] flex-col gap-6 p-4 lg:py-16">
      <h1 className="text-2xl font-bold">내 주문</h1>
      {orders.length > 0 ? (
        <ul className="flex flex-col gap-3">
          {orders.map((order) => (
            <OrderRow key={order.id} order={order} />
          ))}
        </ul>
      ) : (
        <p className="text-sm text-gray-500">
          {isSample ? "아직 주문이 없어요." : "주문 목록은 준비 중이에요."}
        </p>
      )}
    </section>
  );
}

function OrderRow({ order }: { order: Order }) {
  const { product, quantity, corrections } = order;
  const cancelled = order.status === "CANCELLED";
  return (
    <li>
      <Link
        to={`/orders/${order.id}`}
        className="flex flex-col gap-4 border border-gray-200 p-5"
      >
        <p className="flex flex-wrap justify-between gap-x-4 text-[13px] text-gray-500 tabular-nums">
          <span>{dateTime(order.orderedAt)}</span>
          <span>{order.number}</span>
        </p>
        <div className="flex items-center gap-4">
          <ProductImage product={product} className="size-16" />
          <div className="flex min-w-0 flex-1 flex-col gap-1">
            <p
              className={`text-sm font-bold ${cancelled ? "text-gray-500" : "text-brand-600"}`}
            >
              {orderStatusLabels[order.status]}
            </p>
            <p>
              {product.name} · {quantity}개
            </p>
            <p className="font-bold tabular-nums">
              {won(product.price * quantity)}
            </p>
          </div>
        </div>
        {corrections.length > 0 && (
          <p className="bg-gray-100 px-3 py-2 text-sm">
            정정 안내 {corrections.length}건이 있어요.
          </p>
        )}
      </Link>
    </li>
  );
}
