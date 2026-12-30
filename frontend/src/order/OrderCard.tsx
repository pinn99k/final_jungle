import { Link } from "react-router";
import type { MyOrder } from "../api/orders";
import { comma, koreanTime, won } from "../ui/format";
import { FOCUS } from "../ui/parts";

/** 이름과 가격은 상품을 살 때의 값이다. */
export function OrderCard({ order }: { order: MyOrder }) {
  const { orderedAt, items, totalAmount, broadcast } = order;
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
        <span className="shrink-0 rounded-md bg-brand-50 px-2 text-caption-12 leading-6 font-bold text-brand-600">
          주문 완료
        </span>
      </div>
      <ul className="grid gap-4">
        {items.map((item, index) => (
          <li key={index}>
            <Link
              to={`/products/${item.productId}`}
              className={`flex gap-3 rounded-lg ${FOCUS}`}
            >
              <img
                src={item.imageUrl}
                alt=""
                loading="lazy"
                className="size-20 shrink-0 rounded-lg bg-gray-100 object-cover"
              />
              <span className="min-w-0 break-keep wrap-anywhere">
                <span className="line-clamp-2 text-body-15">{item.name}</span>
                {item.optionName && (
                  <span className="block text-body-14 text-gray-500">
                    {item.optionName}
                  </span>
                )}
                <b className="text-title-16 font-extrabold tabular-nums">
                  {won(item.unitPrice)}
                </b>
                <span className="ml-2 text-body-14 text-gray-500 tabular-nums">
                  {comma(item.quantity)}개
                </span>
              </span>
            </Link>
          </li>
        ))}
      </ul>
      <b className="text-title-16 tabular-nums">합계 {won(totalAmount)}</b>
    </article>
  );
}
