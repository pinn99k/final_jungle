import type { BroadcastStatus } from "../api/broadcasts";

const BADGE = "rounded-sm px-2 text-caption-12 leading-6 font-bold";

/** 방송 중, 품절 배지. 둘 다 아니면 자리를 차지하지 않는다. */
export function Badges({
  onAir,
  soldOut,
}: {
  onAir?: boolean;
  soldOut?: boolean;
}) {
  return (
    <span className="flex flex-wrap gap-1 empty:hidden">
      {onAir && (
        <span className={`${BADGE} bg-signal text-white`}>방송 중</span>
      )}
      {soldOut && (
        <span className={`${BADGE} bg-danger-soft text-danger`}>품절</span>
      )}
    </span>
  );
}

/** 방송의 상태. */
export function StatusBadge({ status }: { status: BroadcastStatus }) {
  if (status === "LIVE") return <Badges onAir />;
  return (
    <span className={`${BADGE} bg-gray-900 text-white`}>
      {status === "ENDED" ? "끝남" : "시작 전"}
    </span>
  );
}

/** 주문이나 산 상품 하나의 상태. */
export function OrderBadge({ canceled }: { canceled: boolean }) {
  return (
    <span
      className={`${BADGE} shrink-0 ${canceled ? "bg-gray-100 text-gray-900" : "bg-success-soft text-success"}`}
    >
      {canceled ? "취소됨" : "주문 완료"}
    </span>
  );
}

/** 근거 없이 짐작한 것. 기업이 맞는지 보고 고른다. */
export function GuessBadge() {
  return <span className={`${BADGE} bg-gray-900 text-white`}>추천</span>;
}
