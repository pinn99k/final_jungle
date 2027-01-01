import { useEffect } from "react";
import type { Address, Delivery } from "../api/addresses";

/** 사람이 확인한 것. 버전 없이 남은 것은 무엇을 봤는지 몰라 다시 확인받는다. */
export type Chosen = { addressId: number; version?: number };

export const deliveryOf = ({ id, version }: Address): Delivery => ({
  addressId: id,
  version,
});

/**
 * 고른 배송지. 처음 보일 때 기본 배송지를 붙잡아 둔다. 다른 창에서 기본을 바꾸거나 새로 더해도 바뀌지 않고, 고른 것이 지워지면 다른 것을
 * 대신 고르지 않는다. 확인한 뒤에 내용이 바뀌었으면 다시 확인받는다.
 *
 * @param chosen 아직 고른 적이 없으면 undefined
 */
export function useChoice(
  addresses: Address[] | undefined,
  chosen: Chosen | undefined,
  onChoose: (delivery: Delivery) => void,
) {
  const first = addresses?.[0];
  useEffect(() => {
    if (chosen === undefined && first) onChoose(deliveryOf(first));
  }, [chosen, first, onChoose]);
  const selected = chosen
    ? addresses?.find(({ id }) => id === chosen.addressId)
    : first;
  return {
    selected,
    /** 고른 것이 그사이 지워졌다. */
    isGone: !!chosen && !!addresses && !selected,
    // 버전은 늘기만 한다. 이 창에서 저장한 직후에는 목록이 아직 옛것일 수 있어, 더 새것일 때만 바뀐 것으로 본다.
    isChanged:
      !!chosen &&
      !!selected &&
      (chosen.version === undefined || selected.version > chosen.version),
  };
}
