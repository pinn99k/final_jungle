import type { ReactNode } from "react";
import { type CartItem, canOrder } from "../api/cart";
import { won } from "../ui/format";
import { Button } from "../ui/parts";

type Props = {
  items: CartItem[];
  /** 고른 것. */
  buying: CartItem[];
  sending: boolean;
  locked: boolean;
  onOrder: () => void;
  /** 버튼 위에 알릴 것. */
  children: ReactNode;
};

/** 낼 돈과 주문하기. 담은 것이 많아도 보이게 화면 아래에 붙어 있다. */
export function CartOrderBar({
  items,
  buying,
  sending,
  locked,
  onOrder,
  children,
}: Props) {
  return (
    <div className="sticky bottom-0 z-10 border-t border-gray-200 bg-white pt-4 pb-[max(1rem,env(safe-area-inset-bottom))]">
      <div className="mb-3 *:mt-0! empty:hidden">{children}</div>
      <p className="text-body-14 break-keep text-gray-500">
        누르면 바로 주문되고, 산 뒤에도 내 주문에서 취소할 수 있어요.
      </p>
      <Button
        disabled={locked || buying.length === 0}
        onClick={onOrder}
        className="mt-3 min-h-14 w-full tabular-nums"
      >
        {label(items, buying, sending, locked)}
      </Button>
    </div>
  );
}

function label(
  items: CartItem[],
  buying: CartItem[],
  sending: boolean,
  locked: boolean,
) {
  if (sending) return "주문하는 중";
  // 산 것이 이미 장바구니에서 빠졌다. 지금은 다른 것을 고를 수 없다.
  if (locked && buying.length === 0) return "앞의 주문을 먼저 확인해 주세요";
  if (!items.some(canOrder)) {
    return items.some(({ stock }) => stock > 0)
      ? "수량을 줄이면 살 수 있어요"
      : "지금은 살 수 없어요";
  }
  if (buying.length === 0) return "주문할 상품을 골라 주세요";
  const total = buying.reduce(
    (sum, { price, quantity }) => sum + price * quantity,
    0,
  );
  return `${buying.length}가지 ${won(total)} 주문하기`;
}
