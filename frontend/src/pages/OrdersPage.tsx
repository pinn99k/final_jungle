import { PageTitle } from "../ui/parts";
import { Soon, SoonNote } from "../ui/Soon";

/** 내 주문이 놓일 자리. 주문 하나의 틀을 회색 칸으로 먼저 보인다. */
export function OrdersPage() {
  return (
    <>
      <PageTitle>내 주문</PageTitle>
      <p className="mb-4">
        <SoonNote feature="R-807">
          산 상품이 최근 것부터 여기에 보일 거예요
        </SoonNote>
      </p>
      <ul className="grid gap-4">
        {[0, 1, 2].map((each) => (
          <li
            key={each}
            className="flex flex-wrap items-center gap-4 rounded-xl border border-gray-200 p-4 md:p-6"
          >
            <span className="size-20 shrink-0 rounded-lg bg-gray-100" />
            <span className="grid min-w-0 flex-1 gap-2">
              <span className="h-4 w-24 rounded-sm bg-gray-100" />
              <span className="h-5 w-full max-w-72 rounded-sm bg-gray-100" />
              <span className="h-5 w-28 rounded-sm bg-gray-100" />
            </span>
            <Soon feature="R-819" className="max-sm:w-full">
              주문 취소
            </Soon>
          </li>
        ))}
      </ul>
    </>
  );
}
