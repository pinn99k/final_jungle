import { PageTitle } from "../ui/parts";
import { Soon, SoonNote } from "../ui/Soon";

/** 내 주문이 놓일 자리. 회색 칸으로 틀을 그리면 불러오는 중으로 보여 글과 버튼만 둔다. */
export function OrdersPage() {
  return (
    <>
      <PageTitle>내 주문</PageTitle>
      <div className="flex flex-wrap items-center justify-between gap-4 rounded-xl border border-gray-200 p-4 md:p-6">
        <SoonNote feature="R-807">
          산 상품이 최근 것부터 여기에 보일 거예요
        </SoonNote>
        <Soon feature="R-819" className="max-sm:w-full">
          주문 취소
        </Soon>
      </div>
    </>
  );
}
