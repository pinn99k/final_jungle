import { SoonNote } from "../ui/Soon";

/** 상품의 남은 수량이 놓일 자리. 누가 사면 모두의 화면에서 함께 바뀐다. */
export function StockLeft() {
  return (
    <SoonNote
      feature="R-806"
      className="truncate border-brand-600/45! text-brand-600!"
    >
      남은 수량
    </SoonNote>
  );
}
