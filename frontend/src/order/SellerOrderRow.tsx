import { useState } from "react";
import type { SellerOrder, Parcel } from "../api/sellerOrders";
import { Field } from "../ui/Field";
import { comma, koreanTime, won } from "../ui/format";
import { INPUT } from "../ui/input";
import { Button, FOCUS } from "../ui/parts";

type RowProps = {
  order: SellerOrder;
  disabled: boolean;
  pending: boolean;
  onSave: (parcel?: Parcel) => void;
};

export function SellerOrderRow({ order, disabled, pending, onSave }: RowProps) {
  const { id, items, status, subtotal, canceledAmount } = order;
  const [first] = items;
  const count = items.reduce(
    (total, i) => total + i.quantity - i.canceledQuantity,
    0,
  );
  return (
    <details className="border-b border-gray-200 py-2">
      <summary
        className={FOCUS + " cursor-pointer py-3 text-body-14 tabular-nums"}
      >
        <span className="font-bold">{koreanTime(order.orderedAt)}</span>
        <span className="ml-3 text-gray-500">주문 {id}번</span>
        <span className="mt-2 flex flex-wrap items-baseline justify-between gap-x-4 gap-y-1 text-title-16 font-bold">
          <span className="min-w-0 break-keep wrap-anywhere">
            {first.name}
            {items.length > 1 && " 외 " + (items.length - 1) + "건"}
          </span>
          <span>
            {status === "CANCELED"
              ? "전체 취소"
              : comma(count) + "개 · " + won(subtotal - canceledAmount)}
          </span>
        </span>
      </summary>
      <div className="grid gap-4 pt-2 pb-4 text-body-14 tabular-nums">
        <ul className="grid gap-3">
          {items.map((i) => (
            <li
              key={i.id}
              className="flex flex-wrap justify-between gap-x-6 gap-y-1"
            >
              <div className="min-w-0 break-keep wrap-anywhere">
                <b>{i.name}</b>
                {i.optionName && " · " + i.optionName}
                <p className="mt-1 text-gray-500">
                  {won(i.unitPrice)} × {comma(i.quantity)}개
                  {i.canceledQuantity > 0 &&
                    " · " + comma(i.canceledQuantity) + "개 취소"}
                </p>
              </div>
              <b>
                {i.quantity === i.canceledQuantity
                  ? "취소됨"
                  : (status === "SHIPPED" ? "보낸 수량 " : "보낼 수량 ") +
                    comma(i.quantity - i.canceledQuantity) +
                    "개"}
              </b>
            </li>
          ))}
        </ul>
        {canceledAmount > 0 && (
          <p className="text-right text-gray-500">
            {won(subtotal)} 중 {won(canceledAmount)} 취소
          </p>
        )}
        {status === "NEW" && (
          <Button
            className="justify-self-end"
            disabled={disabled}
            onClick={() => onSave()}
          >
            {pending ? "처리 중" : "배송 준비하기"}
          </Button>
        )}
        {status === "PREPARING" && (
          <ShipmentForm
            order={order}
            disabled={disabled}
            pending={pending}
            onSave={onSave}
          />
        )}
        {status === "SHIPPED" && (
          <p className="break-keep wrap-anywhere">
            <b>배송 중</b> · {order.carrier}{" "}
            <span className="select-all">{order.trackingNumber}</span>
            {order.shippedAt && " · " + koreanTime(order.shippedAt) + " 발송"}
          </p>
        )}
      </div>
    </details>
  );
}

function ShipmentForm({ order, disabled, pending, onSave }: RowProps) {
  const [carrier, setCarrier] = useState("");
  const [tracking, setTracking] = useState("");
  const [review, setReview] = useState<string>();
  const [error, setError] = useState("");
  // 창에 돌아왔을 때 취소된 수량이 있으면 앞의 확인으로 발송하지 않는다.
  const quantities = order.items
    .map((i) => [i.id, i.quantity - i.canceledQuantity])
    .join();
  const parcel = { carrier: carrier.trim(), trackingNumber: tracking.trim() };
  if (review === quantities)
    return (
      <div className="grid gap-3 rounded-xl bg-gray-100 p-4">
        <b className="text-title-16 wrap-anywhere">
          {parcel.carrier} · {parcel.trackingNumber}
        </b>
        <p className="break-keep">
          위 수량을 한 번에 보내요. 등록한 송장은 바꿀 수 없어요.
        </p>
        <div className="flex flex-wrap justify-end gap-2">
          <Button
            tone="plain"
            disabled={pending}
            onClick={() => setReview(undefined)}
          >
            수정
          </Button>
          <Button disabled={disabled} onClick={() => onSave(parcel)}>
            {pending ? "등록 중" : "발송 등록"}
          </Button>
        </div>
      </div>
    );

  return (
    <form
      className="grid gap-3 sm:grid-cols-2"
      onSubmit={(event) => {
        event.preventDefault();
        if (disabled) return;
        if (
          !/^(?=.*[가-힣a-zA-Z])[가-힣a-zA-Z0-9]+(?: [가-힣a-zA-Z0-9]+)*$/.test(
            parcel.carrier,
          )
        ) {
          setError("택배사 이름에 한글이나 영문을 넣어 주세요.");
          return;
        }
        if (
          parcel.trackingNumber.length < 6 ||
          !/^(?=.*[0-9])[A-Za-z0-9]+(?:-[A-Za-z0-9]+)*$/.test(
            parcel.trackingNumber,
          )
        ) {
          setError(
            "송장 번호는 숫자를 포함해 영문, 숫자, 중간 붙임표로 6~40자까지 입력해 주세요.",
          );
          return;
        }
        setError("");
        setReview(quantities);
      }}
    >
      {review && (
        <p className="text-danger sm:col-span-2" role="alert">
          보낼 수량이 바뀌었어요. 다시 확인해 주세요.
        </p>
      )}
      <Field label="택배사">
        <input
          autoComplete="off"
          required
          className={INPUT}
          maxLength={30}
          value={carrier}
          onChange={(e) => setCarrier(e.target.value)}
        />
      </Field>
      <Field label="송장 번호">
        <input
          autoComplete="off"
          required
          className={INPUT}
          maxLength={40}
          value={tracking}
          onChange={(e) => setTracking(e.target.value)}
        />
      </Field>
      {error && (
        <p role="alert" className="break-keep text-danger sm:col-span-2">
          {error}
        </p>
      )}
      <Button
        className="justify-self-end sm:col-span-2"
        type="submit"
        disabled={disabled}
      >
        송장 확인
      </Button>
    </form>
  );
}
