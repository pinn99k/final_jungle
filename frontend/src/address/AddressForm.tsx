import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import {
  addAddress,
  type Address,
  type AddressInput,
  changeAddress,
} from "../api/addresses";
import type { ApiError } from "../api/client";
import { ADDRESSES_KEY, addressesQuery } from "../api/queries";
import { useMember } from "../auth/member";
import { Field, FieldError } from "../ui/Field";
import { INPUT } from "../ui/input";
import { Button } from "../ui/parts";
import { formatPhone } from "./format";
import { PostcodeSearch } from "./PostcodeSearch";

/** 임시 계정(#485)이 주소를 짓지 않고 사 볼 수 있게 채우는 값. 누가 봐도 가짜인 것만 쓴다. */
const SAMPLE = {
  recipient: "체험 손님",
  phone: "010-0000-0000",
  zonecode: "00000",
  address: "체험용 주소",
  detail: "",
};

const EMPTY: AddressInput = {
  recipient: "",
  phone: "",
  zonecode: "",
  address: "",
  detail: "",
  isDefault: false,
};

/**
 * 배송지를 더하거나 고친다. 저장에 실패해도 적던 글은 남는다.
 *
 * @param editing 고치는 것. 없으면 새로 더한다
 */
export function AddressForm({
  memberId,
  editing,
  onSaved,
  onCancel,
  focusOnOpen,
}: {
  memberId: number;
  editing?: Address;
  onSaved: (saved: Address) => void;
  onCancel?: () => void;
  /** 열리면 첫 칸으로 옮긴다. 누른 버튼에서 떨어진 곳에 열리는 화면에서 쓴다. */
  focusOnOpen?: boolean;
}) {
  const client = useQueryClient();
  const isGuest = !!useMember()?.expiresAt;
  const [input, setInput] = useState<AddressInput>(() =>
    editing ? { ...editing, phone: formatPhone(editing.phone) } : EMPTY,
  );
  /** 고치는 배송지의 번호와 보고 있는 버전. 그사이 지워졌으면 새로 더하는 것으로 바뀐다. */
  const [target, setTarget] = useState(
    editing && { id: editing.id, version: editing.version },
  );
  /** 다른 창에서 먼저 저장한 내용. */
  const [theirs, setTheirs] = useState<Address>();
  const [searching, setSearching] = useState(false);

  const save = useMutation<Address, ApiError>({
    mutationFn: () => {
      const written = { ...input, phone: input.phone.replace(/[^0-9]/g, "") };
      return target
        ? changeAddress(memberId, target.id, written, target.version)
        : addAddress(memberId, written);
    },
    // 기본값은 인터넷이 끊기면 실패를 알리지 않고 이어질 때까지 기다린다.
    networkMode: "always",
    onMutate: () => setTheirs(undefined),
    onSuccess: async (saved) => {
      await client.invalidateQueries({ queryKey: ADDRESSES_KEY });
      onSaved(saved);
    },
    onError: async ({ code }) => {
      await client.invalidateQueries({ queryKey: ADDRESSES_KEY });
      if (code === "NOT_FOUND") setTarget(undefined);
      if (code !== "ADDRESS_CHANGED" || !target) return;
      const now = client
        .getQueryData(addressesQuery(memberId).queryKey)
        ?.find(({ id }) => id === target.id);
      if (!now) return setTarget(undefined);
      // 지금 저장된 것을 보인 다음에만 그 버전으로 다시 저장할 수 있다.
      setTheirs(now);
      setTarget({ id: now.id, version: now.version });
    },
  });
  const write = (next: Partial<AddressInput>) => {
    setInput({ ...input, ...next });
  };

  return (
    <form
      aria-label={editing ? "배송지 고치기" : "배송지 더하기"}
      className="grid gap-4"
      onSubmit={(event) => {
        event.preventDefault();
        if (!save.isPending) save.mutate();
      }}
    >
      <p className="text-caption-13 break-keep text-gray-500">
        실제로 배송되지 않아요. 실제 주소를 적지 않아도 돼요.
      </p>
      <fieldset disabled={save.isPending} className="contents">
        {isGuest && !editing && (
          <Button
            tone="plain"
            onClick={() => {
              write(SAMPLE);
              setSearching(false);
            }}
          >
            체험용 주소 넣기
          </Button>
        )}
        <Field label="받는 사람">
          <input
            name="recipient"
            autoFocus={focusOnOpen}
            autoComplete="name"
            required
            maxLength={30}
            pattern=".*\S.*"
            title="받는 사람을 적어 주세요."
            value={input.recipient}
            onChange={(event) => write({ recipient: event.target.value })}
            className={INPUT}
          />
        </Field>
        <Field label="전화번호">
          <input
            name="phone"
            type="tel"
            inputMode="numeric"
            autoComplete="tel-national"
            required
            maxLength={20}
            pattern="[\- ]*([0-9][\- ]*){9,11}"
            title="숫자 9자리에서 11자리로 적어 주세요."
            value={input.phone}
            onChange={(event) => write({ phone: event.target.value })}
            className={INPUT}
          />
        </Field>
        <div className="grid gap-2">
          <Button tone="plain" onClick={() => setSearching(!searching)}>
            {searching ? "주소 찾기 닫기" : "주소 찾기"}
          </Button>
          {searching && (
            <PostcodeSearch
              onFound={(found) => {
                write(found);
                setSearching(false);
              }}
            />
          )}
        </div>
        <Field label="우편번호">
          <input
            name="zonecode"
            inputMode="numeric"
            autoComplete="postal-code"
            required
            maxLength={5}
            pattern="[0-9]{5}"
            title="숫자 5자리로 적어 주세요."
            value={input.zonecode}
            onChange={(event) => write({ zonecode: event.target.value })}
            className={INPUT}
          />
        </Field>
        <Field label="주소">
          <input
            name="address"
            autoComplete="address-line1"
            required
            maxLength={200}
            pattern=".*\S.*"
            title="주소를 적어 주세요."
            value={input.address}
            onChange={(event) => write({ address: event.target.value })}
            className={INPUT}
          />
        </Field>
        <Field label="상세 주소" optional>
          <input
            name="detail"
            autoComplete="address-line2"
            maxLength={100}
            value={input.detail}
            onChange={(event) => write({ detail: event.target.value })}
            className={INPUT}
          />
        </Field>
        <label className="flex min-h-11 items-center gap-2 text-body-15">
          <input
            type="checkbox"
            className="size-5"
            checked={input.isDefault}
            onChange={(event) => write({ isDefault: event.target.checked })}
          />
          기본 배송지로 쓰기
        </label>
        {theirs && (
          <div role="alert" className="text-body-14 break-keep text-danger">
            <p>
              다른 창에서 먼저 고쳤어요. 다시 저장하면 지금 적은 것으로
              바뀌어요.
            </p>
            <p className="mt-1 wrap-anywhere text-gray-900">
              저장된 내용: {theirs.recipient}, {formatPhone(theirs.phone)}, (
              {theirs.zonecode}) {theirs.address} {theirs.detail}
            </p>
          </div>
        )}
        {save.error && !theirs && (
          <FieldError>
            {save.error.code === "NOT_FOUND" ||
            save.error.code === "ADDRESS_CHANGED"
              ? "다른 창에서 지운 배송지예요. 저장하면 새 배송지로 더해요."
              : save.error.message}
          </FieldError>
        )}
        <div className="flex gap-2">
          {onCancel && (
            <Button tone="plain" onClick={onCancel} className="grow">
              그만두기
            </Button>
          )}
          <Button type="submit" tone="plain" className="grow-2">
            {save.isPending ? "저장하는 중" : "배송지 저장하기"}
          </Button>
        </div>
      </fieldset>
    </form>
  );
}
