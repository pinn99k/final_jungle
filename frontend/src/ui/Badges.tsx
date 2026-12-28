import type { BroadcastStatus } from "../api/broadcasts";

const BADGE = "rounded-sm px-2 text-caption-12 leading-6 font-bold";

/** LIVE, 품절 배지. 둘 다 아니면 자리를 차지하지 않는다. */
export function Badges({
  onAir,
  soldOut,
}: {
  onAir?: boolean;
  soldOut?: boolean;
}) {
  return (
    <span className="flex flex-wrap gap-1 empty:hidden">
      {onAir && <span className={`${BADGE} bg-live text-white`}>LIVE</span>}
      {soldOut && (
        <span
          className={`${BADGE} bg-gray-100 text-soldout dark:bg-dark-raised dark:text-dark-muted`}
        >
          품절
        </span>
      )}
    </span>
  );
}

/** 방송의 상태. */
export function StatusBadge({ status }: { status: BroadcastStatus }) {
  if (status === "LIVE") return <Badges onAir />;
  if (status === "ENDED") {
    return (
      <span
        className={`${BADGE} bg-gray-100 text-gray-600 dark:bg-dark-raised dark:text-dark-text`}
      >
        방송 종료
      </span>
    );
  }
  return <span className={`${BADGE} bg-gray-900 text-white`}>시작 전</span>;
}

/** 근거 없이 짐작한 것. 기업이 맞는지 보고 고른다. */
export function GuessBadge() {
  return <span className={`${BADGE} bg-gray-900 text-white`}>추천</span>;
}
