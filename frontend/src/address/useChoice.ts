import { useEffect } from "react";
import type { Address } from "../api/addresses";

/**
 * 고른 배송지. 처음 보일 때 기본 배송지를 붙잡아 둔다. 다른 창에서 기본을 바꾸거나 새로 더해도 바뀌지 않고, 고른 것이 지워지면 다른 것을
 * 대신 고르지 않는다.
 *
 * @param chosenId 아직 고른 적이 없으면 undefined
 */
export function useChoice(
  addresses: Address[] | undefined,
  chosenId: number | undefined,
  onChoose: (id: number) => void,
) {
  const first = addresses?.[0]?.id;
  useEffect(() => {
    if (chosenId === undefined && first !== undefined) onChoose(first);
  }, [chosenId, first, onChoose]);
  const selected = addresses?.find(({ id }) => id === (chosenId ?? first));
  return {
    selected,
    /** 고른 것이 그사이 지워졌다. */
    isGone: chosenId !== undefined && !!addresses && !selected,
  };
}
