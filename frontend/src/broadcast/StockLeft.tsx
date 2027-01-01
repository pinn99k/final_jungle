import { ChangeSignal } from "../ui/ChangeSignal";
import type { BroadcastProduct } from "../api/broadcasts";
import { comma } from "../ui/format";

/** 가격 옆의 남은 수량. 누가 사면 모두의 화면에서 함께 바뀐다. 품절은 배지와 버튼이 알린다. */
export function StockLeft({ product }: { product: BroadcastProduct }) {
  const left = product.options.reduce((sum, { stock }) => sum + stock, 0);
  if (left === 0) return null;
  return (
    <span className="min-w-0 truncate text-caption-13 font-normal text-gray-500 tabular-nums">
      <ChangeSignal value={left}>{comma(left)}개 남음</ChangeSignal>
    </span>
  );
}
