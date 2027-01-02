import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useEffect, useEffectEvent, useState } from "react";
import {
  type Address,
  removeAddress,
  setDefaultAddress,
} from "../api/addresses";
import { ApiError } from "../api/client";
import { ADDRESSES_KEY } from "../api/queries";
import { ConfirmButton } from "../ui/ConfirmButton";
import { FieldError } from "../ui/Field";
import { Button } from "../ui/parts";
import { AddressForm } from "./AddressForm";
import { AddressText, DeliveryLoading } from "./DeliveryPicker";
import { useAddresses } from "./useAddresses";

/** 내 정보의 배송지. 더하고, 고치고, 지우고, 기본을 정한다(R-818). */
export function AddressBook({
  memberId,
  onFailure,
}: {
  memberId: number;
  /** 로그인이 풀렸거나 계정이 바뀌었다. */
  onFailure: (failure: ApiError) => void;
}) {
  const client = useQueryClient();
  const { addresses, error, refetch, lost } = useAddresses(memberId);
  const [form, setForm] = useState<"add" | Address>();
  const report = useEffectEvent((code: string) =>
    onFailure(new ApiError(code, "")),
  );
  useEffect(() => {
    if (lost) report(lost);
  }, [lost]);

  const change = useMutation<unknown, ApiError, () => Promise<unknown>>({
    mutationFn: (send) => send(),
    networkMode: "always",
    // 실패해도 다시 읽는다. 다른 창에서 바꾼 것이 보여야 다시 누를 수 있다.
    onSettled: () => client.invalidateQueries({ queryKey: ADDRESSES_KEY }),
    onError: (failure) => {
      if (["UNAUTHORIZED", "FORBIDDEN"].includes(failure.code))
        onFailure(failure);
    },
  });

  return (
    <section aria-labelledby="address-title" className="grid gap-5">
      <h2 id="address-title" className="text-heading-20 font-bold">
        배송지
      </h2>
      {!addresses ? (
        <DeliveryLoading error={error} onRetry={refetch} />
      ) : (
        <>
          {addresses.length === 0 && form === undefined && (
            <p className="text-body-15">저장한 배송지가 없어요.</p>
          )}
          <ul className="grid gap-4">
            {addresses.map((address) => (
              <li
                key={address.id}
                className="grid gap-3 rounded-xl border border-gray-200 p-4"
              >
                {address.isDefault && (
                  <p className="text-caption-13 font-bold text-brand-600">
                    기본 배송지
                  </p>
                )}
                <AddressText address={address} />
                <div className="flex flex-wrap gap-2">
                  <Button
                    tone="plain"
                    disabled={change.isPending}
                    onClick={() => setForm(address)}
                  >
                    고치기
                  </Button>
                  {!address.isDefault && (
                    <Button
                      tone="plain"
                      disabled={change.isPending}
                      onClick={() =>
                        change.mutate(() =>
                          setDefaultAddress(memberId, address.id),
                        )
                      }
                    >
                      기본으로 정하기
                    </Button>
                  )}
                  <RemoveButton
                    address={address}
                    isBusy={change.isPending}
                    onRemove={(version) =>
                      // 확인을 묻는 사이에 고쳤으면 서버가 거절한다.
                      change.mutate(() =>
                        removeAddress(memberId, address.id, version),
                      )
                    }
                  />
                </div>
              </li>
            ))}
          </ul>
          {change.error && <FieldError>{change.error.message}</FieldError>}
          {form !== undefined ? (
            <AddressForm
              key={form === "add" ? "add" : form.id}
              memberId={memberId}
              editing={form === "add" ? undefined : form}
              focusOnOpen
              onSaved={() => setForm(undefined)}
              onCancel={() => setForm(undefined)}
            />
          ) : (
            <div>
              <Button tone="plain" onClick={() => setForm("add")}>
                배송지 더하기
              </Button>
            </div>
          )}
        </>
      )}
    </section>
  );
}

/** 지우기. 묻는 창을 연 때의 배송지를 보이고 그 버전을 보낸다. */
function RemoveButton({
  address,
  isBusy,
  onRemove,
}: {
  address: Address;
  isBusy: boolean;
  onRemove: (version: number) => void;
}) {
  const [seen, setSeen] = useState(address);
  return (
    <div
      className="contents"
      onClickCapture={({ currentTarget }) => {
        // 창 안에서 누른 것은 여는 것이 아니다.
        if (!currentTarget.querySelector("dialog")?.open) setSeen(address);
      }}
    >
      <ConfirmButton
        tone="plain"
        isBusy={isBusy}
        busyLabel="지우기"
        title="배송지를 지울까요?"
        about={`${seen.recipient}님의 배송지를 지워요. 되돌릴 수 없어요. 이미 한 주문의 받는 곳은 남아요.`}
        cancel="그대로 두기"
        confirm="지우기"
        confirmTone="danger"
        onConfirm={() => onRemove(seen.version)}
      >
        지우기
      </ConfirmButton>
    </div>
  );
}
