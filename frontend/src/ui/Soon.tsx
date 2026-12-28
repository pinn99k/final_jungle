import type { ReactNode } from "react";

/** 점선은 어디서나 '아직 안 됨'이라는 뜻으로만 쓴다. */
const DASHED =
  "border border-dashed border-gray-400 text-gray-500 dark:border-dark-muted dark:text-dark-muted";

/** 일하는 사람만 보는 자리. 손님 화면에서는 shown을 붙인 것만 보인다. */
const FOR_STAFF: Props["feature"][] = ["R-301", "R-302", "R-402"];

type Props = {
  /** 요구사항 번호. 이 번호로 찾아 진짜 버튼으로 바꾼다. */
  feature: `R-${number}`;
  /** 손님에게도 보인다. 첫 화면과 상단 바에만 쓴다. */
  shown?: boolean;
  className?: string;
  children: ReactNode;
};

/**
 * 자리만 잡아 둔 버튼. 아직 만들지 않은 기능이라 눌리지 않는다. relative가 없으면 읽어 주기만 하는 '준비 중'이 스크롤 칸을
 * 벗어나 화면 전체가 길어진다.
 */
export function Soon({ feature, shown, className = "", children }: Props) {
  if (!shown && !FOR_STAFF.includes(feature)) return null;
  return (
    <button
      type="button"
      disabled
      title="준비 중"
      data-feature={feature}
      className={`relative inline-flex min-h-11 shrink-0 cursor-not-allowed items-center justify-center gap-1.5 rounded-lg px-4 text-body-15 font-medium ${DASHED} ${className}`}
    >
      {children}
      <span className="sr-only">준비 중</span>
    </button>
  );
}

/** 자리만 잡아 둔 글이나 숫자. */
export function SoonNote({ feature, shown, className = "", children }: Props) {
  if (!shown && !FOR_STAFF.includes(feature)) return null;
  return (
    <span
      title="준비 중"
      data-feature={feature}
      className={`rounded-sm px-2 text-caption-12 leading-6 ${DASHED} ${className}`}
    >
      {children}
    </span>
  );
}
