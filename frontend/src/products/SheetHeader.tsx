import type { Ref } from "react";
import { CloseIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import shopper from "./shopper.webp";

/** 짧은 휴대폰에서는 영상이 조금이라도 보이게 한다. 버튼 줄은 아래 안전 영역 안에 남긴다. */
export const SHEET =
  "mt-auto max-h-none w-full max-w-none rounded-t-2xl bg-white text-gray-900 shadow-float shopping-sheet backdrop:bg-gray-900/35 md:m-auto md:rounded-2xl motion-safe:transition-[translate,opacity] motion-safe:duration-200 motion-safe:starting:translate-y-5 motion-safe:starting:opacity-0";
export const SHEET_BODY =
  "flex max-h-[max(66dvh,min(100dvh,24rem))] flex-col md:max-h-[min(88dvh,48rem)] pb-[max(1rem,env(safe-area-inset-bottom))]";
export const SHEET_SCROLL =
  "min-h-0 overflow-y-auto overscroll-contain px-4 py-4 md:px-6 md:py-5 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-brand-600";

export function SheetHeader({
  id,
  title,
  heading,
  onClose,
  busy,
}: {
  id: string;
  title: string;
  heading?: Ref<HTMLHeadingElement>;
  onClose: () => void;
  busy?: boolean;
}) {
  return (
    <div className="flex shrink-0 items-center gap-2 sheet-header py-1.5 pr-2 pl-3 md:py-2 md:pr-4 md:pl-5">
      <img
        src={shopper}
        className="w-15 -my-1 shrink-0 max-[360px]:w-12 md:w-19"
        width="400"
        height="347"
        alt=""
      />
      <h2
        ref={heading}
        id={id}
        tabIndex={-1}
        className="flex-1 text-title-16 font-extrabold break-keep outline-none md:text-heading-20"
      >
        {title}
      </h2>
      <button
        type="button"
        disabled={busy}
        onClick={onClose}
        aria-label="창 닫기"
        className={`grid size-11 shrink-0 place-items-center rounded-full text-gray-900 bg-white/55 hover:bg-white disabled:opacity-40 ${FOCUS}`}
      >
        <CloseIcon />
      </button>
    </div>
  );
}
