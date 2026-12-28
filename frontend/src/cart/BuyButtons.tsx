import { CartIcon } from "../ui/icons";
import { Button } from "../ui/parts";
import type { Buying } from "./useBuying";

/** 담기와 사기. 휴대폰에서는 화면 아래에도 붙는다. */
export function BuyButtons({ buying }: { buying: Buying }) {
  const { soldOut, add, buy } = buying;
  return (
    <div className="grid grid-cols-2 gap-2">
      <Button
        tone="plain"
        disabled={soldOut}
        onClick={add}
        className="min-h-14 gap-1.5 px-2!"
      >
        <CartIcon />
        장바구니 담기
      </Button>
      <Button disabled={soldOut} onClick={buy} className="min-h-14">
        {soldOut ? "품절" : "구매"}
      </Button>
    </div>
  );
}
