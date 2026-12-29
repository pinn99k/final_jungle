import type { BroadcastProduct } from "../api/broadcasts";
import { won } from "../ui/format";
import { Button } from "../ui/parts";
import { isSoldOut, type useOrder } from "./useOrder";

type Props = {
  product: BroadcastProduct;
  order: ReturnType<typeof useOrder>;
  /** 한 화면에 하나만 칠한다. */
  tone?: "primary" | "plain";
  className?: string;
  onOpening?: () => void;
  withPrice?: boolean;
};

/** 누르면 구매 창이 열린다. 살 수 있는지는 창과 서버가 정한다. */
export function BuyButton({
  product,
  order,
  tone = "primary",
  className,
  withPrice,
  onOpening,
}: Props) {
  const unknown = order.isUnknown(product.id);
  const soldOut = !unknown && isSoldOut(product);
  const label = unknown
    ? "주문 확인"
    : soldOut
      ? "품절"
      : withPrice
        ? `${won(product.price)} 구매하기`
        : "구매";
  return (
    <Button
      tone={tone}
      aria-label={`${product.name} ${label}`}
      disabled={soldOut}
      aria-haspopup="dialog"
      onClick={() => {
        onOpening?.();
        order.open(product);
      }}
      className={`shrink-0 ${className ?? ""}`}
    >
      {label}
    </Button>
  );
}
