import { BuyerInquiries } from "./OrderInquiries";
import { CopyNumber } from "./CopyNumber";
import { trackingLabels } from "./orderLabels";
import { Link } from "react-router";
import type { MyOrder, MyOrderItem } from "../api/orders";
import { OrderBadge } from "../ui/Badges";
import { comma, koreanTime, won } from "../ui/format";
import { FOCUS } from "../ui/parts";
import { CancelButton } from "./CancelButton";

/** 주문 하나. 취소한 것도 지우지 않고 무엇을 언제 취소했는지 남긴다. */
export function OrderCard({ order }: { order: MyOrder }) {
  const { orderedAt, items, totalAmount, canceledAmount, refundingAmount } =
    order;
  const allCanceled = canceledAmount === totalAmount;
  const [{ broadcast }] = items;
  const shipments = new Map<number, Shipment>();
  let group = 0;
  for (const { carrier, code, itemIds } of trackingLabels(items)) {
    const bundle = itemIds.length > 1 ? ++group : null;
    for (const id of itemIds) {
      shipments.set(id, { carrier, code, bundle, first: id === itemIds[0] });
    }
  }
  /** 모두 한 방송에서 샀으면 상품마다 되풀이하지 않고 위에 한 번 적는다. */
  const fromOne = items.every((item) => item.broadcast?.id === broadcast?.id);
  return (
    <article className="grid gap-4 py-6">
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          <h2 className="text-body-15 font-bold">{koreanTime(orderedAt)}</h2>
          <CopyNumber label="주문번호" value={String(order.id)} />
          {fromOne && <BoughtIn broadcast={broadcast} />}
        </div>
        <OrderBadge canceled={allCanceled} />
      </div>
      <ul className="grid gap-4">
        {items.map((item) => (
          <li key={item.id}>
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
                <b className="block text-title-16 font-extrabold tabular-nums">
                  {won(item.unitPrice)}
                </b>
                <span className="text-body-14 text-gray-500 tabular-nums">
                  {comma(item.quantity)}개{!allCanceled && canceledPart(item)}
                </span>
                {!fromOne && <BoughtIn broadcast={item.broadcast} />}
              </span>
            </Link>
            {item.shipping && (
              <div className="mt-2 ml-24 text-body-14 break-keep wrap-anywhere text-gray-700 tabular-nums">
                {item.shipping.status === "SHIPPED" ? (
                  <ShipmentInfo shipment={shipments.get(item.id)} />
                ) : (
                  "준비 중"
                )}
              </div>
            )}
          </li>
        ))}
      </ul>
      {/* 취소해서 버튼이 없어지거나 줄이 늘어도 아래의 주문이 움직이지 않게 높이를 지킨다. */}
      <div className="flex min-h-12 flex-wrap items-center justify-between gap-x-4 gap-y-1">
        <div aria-live="polite" className="tabular-nums">
          <b className="block text-title-16">
            합계 {won(allCanceled ? totalAmount : totalAmount - canceledAmount)}
          </b>
          {canceledAmount > 0 && !allCanceled && (
            <span className="block text-body-14 text-gray-500">
              {won(totalAmount)}에서 {won(canceledAmount)} 취소
            </span>
          )}
          {refundingAmount > 0 && (
            <span className="block text-body-14 text-gray-500">
              {won(refundingAmount)} 환불하는 중
            </span>
          )}
        </div>
        {/* 한 상품이 발송되면 다른 상품 하나가 자동 선택될 수 있어 열린 취소 창을 닫는다. */}
        <CancelButton
          key={items
            .filter((item) => item.shipping?.status === "SHIPPED")
            .map((item) => item.id)
            .join()}
          order={order}
        />
      </div>
      <BuyerInquiries order={order} />
    </article>
  );
}

type Shipment = {
  carrier: string;
  code: string;
  bundle: number | null;
  first: boolean;
};

function ShipmentInfo({ shipment }: { shipment?: Shipment }) {
  if (!shipment) return "배송 중";
  const { carrier, code, bundle, first } = shipment;
  if (!first) return `배송 중 · 묶음 ${bundle}에 함께 보냈어요`;
  return (
    <>
      배송 중{bundle && ` · 묶음 ${bundle}`}
      <CopyNumber
        key={carrier + "/" + code}
        label={carrier + " 송장번호"}
        value={code}
      />
    </>
  );
}

/** 어느 방송에서 샀는지. 방송과 상관없이 샀으면 아무것도 없다. */
function BoughtIn({ broadcast }: Pick<MyOrderItem, "broadcast">) {
  return (
    broadcast && (
      <span className="block text-body-14 wrap-anywhere text-gray-500">
        {broadcast.title} · {broadcast.hostNickname}
      </span>
    )
  );
}

function canceledPart({ quantity, canceledQuantity }: MyOrderItem) {
  if (canceledQuantity === 0) return null;
  return canceledQuantity === quantity
    ? " · 취소됨"
    : ` · ${comma(canceledQuantity)}개 취소됨`;
}
