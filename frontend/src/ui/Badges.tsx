import type { Role } from "../api/auth";
import type { BroadcastStatus } from "../api/broadcasts";

const BADGE =
  "inline-flex w-fit shrink-0 items-center whitespace-nowrap rounded-md px-2 text-caption-12 leading-6 font-extrabold";

const ROLE_NAMES: Record<Role, string> = {
  BUYER: "소비자",
  SHOWHOST: "쇼호스트",
  COMPANY: "기업",
  ADMIN: "운영자",
};

export function RoleBadge({ role }: { role: Role }) {
  return (
    <span className={`${BADGE} bg-brand-50 text-brand-600`}>
      {ROLE_NAMES[role]}
    </span>
  );
}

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
        <span className={`${BADGE} gap-1.5 bg-signal text-white`}>
          <svg
            aria-hidden="true"
            className="size-3"
            viewBox="0 0 12 12"
            fill="none"
            stroke="currentColor"
            strokeWidth="2"
            strokeLinecap="round"
          >
            <path d="M1.5 4v4M6 1v10M10.5 3v6" />
          </svg>
          방송 중
        </span>
      )}
      {soldOut && (
        <span className={`${BADGE} bg-danger-soft text-danger`}>품절</span>
      )}
    </span>
  );
}

/** 모집 글의 상태. */
export function RecruitmentBadge({ open }: { open: boolean }) {
  return (
    <span
      className={`${BADGE} ${open ? "bg-brand-50 text-brand-600" : "bg-gray-100 text-gray-500"}`}
    >
      {open ? "모집 중" : "마감"}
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

/** 이미 지원한 모집 글. */
export function AppliedBadge() {
  return <span className={`${BADGE} bg-gray-100 text-gray-900`}>지원함</span>;
}

/** 이번에 처음 보는 알림. */
export function NewNotificationBadge() {
  return <span className={`${BADGE} bg-brand-50 text-brand-600`}>새 알림</span>;
}

/** 방송의 상태. */
export function StatusBadge({ status }: { status: BroadcastStatus }) {
  if (status === "LIVE") return <Badges onAir />;
  const ended = status === "ENDED";
  return (
    <span
      className={`${BADGE} ${ended ? "bg-gray-100 text-gray-500" : "bg-brand-50 text-brand-600"}`}
    >
      {ended ? "끝남" : "시작 전"}
    </span>
  );
}
