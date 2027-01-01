import { CARD_GRID } from "./parts";

const shimmer = "rounded-lg bg-gray-100 motion-safe:animate-pulse";
function Lines() {
  return (
    <div className="flex min-w-0 grow flex-col gap-2">
      <span className={"h-4 w-4/5 " + shimmer} />
      <span className={"h-4 w-1/2 " + shimmer} />
    </div>
  );
}

/** 실제 카드와 같은 열을 쓰되 이전 목록이 있으면 로딩 윤곽으로 덮지 않는다. */
export function ProductLoading({
  row = false,
  label = "상품을 불러오는 중",
}: {
  row?: boolean;
  label?: string;
}) {
  return (
    <div role="status">
      <p className="sr-only">{label}</p>
      <div
        aria-hidden
        className={
          row
            ? "flex gap-3 overflow-hidden py-1 md:grid md:grid-cols-6 md:gap-4"
            : CARD_GRID
        }
      >
        {Array.from({ length: row ? 6 : 10 }, (_, i) => (
          <div
            key={i}
            className={row ? "w-36 shrink-0 md:w-auto md:min-w-0" : "min-w-0"}
          >
            <div
              className={"product-art mb-3 aspect-square w-full " + shimmer}
            />
            <Lines />
          </div>
        ))}
      </div>
    </div>
  );
}

export function DetailLoading() {
  return (
    <div role="status">
      <p className="sr-only">상품 정보를 불러오는 중</p>
      <div aria-hidden className="product-detail">
        <div className={"aspect-square w-full rounded-xl " + shimmer} />
        <div className="detail-summary space-y-5">
          <div className={"h-4 w-24 " + shimmer} />
          <div className={"h-8 w-4/5 " + shimmer} />
          <div className={"h-9 w-32 " + shimmer} />
          <Lines />
          <div className={"h-14 w-full " + shimmer} />
        </div>
      </div>
    </div>
  );
}

export function ListLoading({
  label,
  photo = true,
}: {
  label: string;
  photo?: boolean;
}) {
  return (
    <div role="status">
      <p className="sr-only">{label} 불러오는 중</p>
      <div
        aria-hidden
        className={
          "divide-y divide-gray-200 border-y border-gray-200 " +
          (photo ? "max-w-180" : "")
        }
      >
        {[0, 1, 2].map((i) => (
          <div key={i} className="flex min-h-24 items-center gap-4 py-5">
            {photo && <span className={"size-20 shrink-0 " + shimmer} />}
            <Lines />
          </div>
        ))}
      </div>
    </div>
  );
}
