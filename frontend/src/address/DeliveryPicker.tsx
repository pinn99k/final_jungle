import { useEffect, useState } from "react";
import type { Address, Delivery } from "../api/addresses";
import { Button, Notice } from "../ui/parts";
import { CHOICE } from "../ui/input";
import { AddressForm } from "./AddressForm";
import { formatPhone } from "./format";
import { deliveryOf } from "./useChoice";

export function AddressText({ address }: { address: Address }) {
  return (
    <div className="min-w-0 text-body-14 wrap-anywhere">
      <p className="font-bold">
        {address.recipient} · {formatPhone(address.phone)}
      </p>
      <p>
        ({address.zonecode}) {address.address} {address.detail}
      </p>
    </div>
  );
}

/** 주문서와 구매 창의 받는 곳. 보고, 고르고, 더하고, 고친다. */
export function DeliveryPicker({
  memberId,
  addresses,
  selected,
  isGone,
  isChanged,
  form,
  onForm,
  onChoose,
}: {
  memberId: number;
  addresses: Address[];
  selected: Address | undefined;
  isGone: boolean;
  /** 확인한 뒤에 내용이 바뀌었다. */
  isChanged: boolean;
  /** 열어 둔 주소 칸. "add"이거나 고치는 배송지. */
  form: "add" | Address | undefined;
  onForm: (form: "add" | Address | undefined) => void;
  onChoose: (delivery: Delivery) => void;
}) {
  const [choosing, setChoosing] = useState(false);
  const opened = form ?? (addresses.length === 0 ? "add" : undefined);
  // 저절로 연 칸도 붙잡아 둔다. 다른 창에서 배송지를 더해도 적던 글이 남고, 저장하거나 그만둘 때까지 결제를 막는다.
  const empty = addresses.length === 0;
  useEffect(() => {
    if (empty && !form) onForm("add");
  }, [empty, form, onForm]);
  const saved = (address: Address) => {
    onChoose(deliveryOf(address));
    onForm(undefined);
    setChoosing(false);
  };

  return (
    <section aria-label="받는 곳" className="grid gap-3">
      <h3 className="text-title-16 font-bold">받는 곳</h3>
      {isGone && (
        <p role="alert" className="text-body-14 break-keep text-danger">
          고른 배송지가 지워졌어요. 받는 곳을 다시 골라 주세요.
        </p>
      )}
      {opened ? (
        <AddressForm
          key={opened === "add" ? "add" : opened.id}
          memberId={memberId}
          editing={opened === "add" ? undefined : opened}
          onSaved={saved}
          onCancel={addresses.length > 0 ? () => onForm(undefined) : undefined}
        />
      ) : (
        <>
          {isChanged && (
            <p role="alert" className="text-body-14 break-keep text-danger">
              받는 곳이 바뀌었어요. 주소를 확인해 주세요.
            </p>
          )}
          {choosing || !selected ? (
            <ul className="grid gap-2">
              {addresses.map((address) => (
                <li key={address.id}>
                  <label className={`${CHOICE} w-full gap-3 py-2`}>
                    <input
                      type="radio"
                      name="delivery"
                      className="shrink-0"
                      checked={selected?.id === address.id}
                      onChange={() => {
                        onChoose(deliveryOf(address));
                        setChoosing(false);
                      }}
                    />
                    <AddressText address={address} />
                  </label>
                </li>
              ))}
            </ul>
          ) : (
            <div className="rounded-xl bg-gray-50 p-4">
              <AddressText address={selected} />
            </div>
          )}
          <div className="flex flex-wrap gap-2">
            {isChanged && selected && (
              <Button onClick={() => onChoose(deliveryOf(selected))}>
                이 주소 확인
              </Button>
            )}
            {selected && addresses.length > 1 && (
              <Button tone="plain" onClick={() => setChoosing(!choosing)}>
                {choosing ? "접기" : "다른 곳 고르기"}
              </Button>
            )}
            {selected && (
              <Button tone="plain" onClick={() => onForm(selected)}>
                고치기
              </Button>
            )}
            <Button tone="plain" onClick={() => onForm("add")}>
              배송지 더하기
            </Button>
          </div>
        </>
      )}
    </section>
  );
}

/** 배송지를 아직 못 읽었을 때. */
export function DeliveryLoading({
  error,
  onRetry,
}: {
  error: { message: string } | null;
  onRetry: () => void;
}) {
  return error ? (
    <Notice onRetry={onRetry}>{error.message}</Notice>
  ) : (
    <p role="status" className="text-body-14 text-gray-500">
      받는 곳 불러오는 중
    </p>
  );
}
