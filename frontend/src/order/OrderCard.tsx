import { Link } from "react-router";
import type { MyOrder } from "../api/orders";
import { OrderBadge } from "../ui/Badges";
import { comma, koreanTime, won } from "../ui/format";
import { FOCUS } from "../ui/parts";
import { CancelButton } from "./CancelButton";

/** 주문 하나. 취소한 주문도 지우지 않고 취소한 때를 남긴다. */
export function OrderCard({ order }: { order: MyOrder }) {
  const { orderedAt, canceledAt, broadcast, items, totalAmount } = order;
  return (
    <article className="grid gap-4 py-6">
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          <h2 className="text-body-15 font-bold">{koreanTime(orderedAt)}</h2>
          {broadcast && (
            <p className="text-body-14 wrap-anywhere text-gray-500">
              {broadcast.title} · {broadcast.hostNickname}
            </p>
          )}
        </div>
        <OrderBadge canceled={canceledAt !== null} />
      </div>
      <ul className="grid gap-4">
        {items.map(({ productId, name, imageUrl, unitPrice, quantity }) => (
          <li key={productId}>
            <Link
              to={`/products/${productId}`}
              className={`flex gap-3 rounded-lg ${FOCUS}`}
            >
              <img
                src={imageUrl}
                alt=""
                className="size-20 shrink-0 rounded-lg bg-gray-100 object-cover"
              />
              <span className="min-w-0 break-keep wrap-anywhere">
                <span className="line-clamp-2 text-body-15">{name}</span>
                <b className="block text-title-16 font-extrabold tabular-nums">
                  {won(unitPrice)}
                </b>
                <span className="text-body-14 text-gray-500 tabular-nums">
                  {comma(quantity)}개
                </span>
              </span>
            </Link>
          </li>
        ))}
      </ul>
      {/* 취소해서 버튼이 없어져도 아래의 주문이 움직이지 않게 높이를 지킨다. */}
      <div className="flex min-h-11 flex-wrap items-center justify-between gap-x-4 gap-y-1">
        <b className="text-title-16 tabular-nums">합계 {won(totalAmount)}</b>
        <CancelButton order={order} />
      </div>
    </article>
  );
}
