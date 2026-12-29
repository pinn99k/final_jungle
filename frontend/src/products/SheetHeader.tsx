import type { Ref } from "react";
import { CloseIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";

/** 짧은 휴대폰에서는 영상이 조금이라도 보이게 한다. 버튼 줄은 아래 안전 영역 안에 남긴다. */
export const SHEET =
  "mt-auto max-h-none w-full max-w-none rounded-t-2xl bg-white text-gray-900 shadow-float backdrop:bg-gray-900/35 md:m-auto md:rounded-2xl motion-safe:transition-[translate,opacity] motion-safe:duration-200 motion-safe:starting:translate-y-5 motion-safe:starting:opacity-0";
/** 방송을 보는 넓은 화면에서는 채팅 자리에 연다. 고르는 동안에도 영상이 가려지지 않는다. 왼쪽은 누르면 창이 닫히므로 옅게 어둡게 한다. 97px은 상단 바와 위아래 여백이다. */
export const SHEET_BESIDE_VIDEO =
  "xl:mt-[81px] xl:mr-4 xl:mb-4 xl:ml-auto xl:h-[calc(100dvh-97px)] xl:max-w-96 xl:rounded-xl xl:border xl:border-gray-200 xl:shadow-none xl:backdrop:bg-gray-900/20";
export const SHEET_BODY =
  "flex max-h-[max(66dvh,min(100dvh,24rem))] flex-col md:max-h-[min(88dvh,48rem)] pb-[max(1rem,env(safe-area-inset-bottom))]";
export const SHEET_SCROLL =
  "min-h-0 grow overflow-y-auto overscroll-contain px-4 py-4 md:px-6 md:py-5 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-brand-600";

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
    <div className="flex shrink-0 items-center gap-2 border-b border-gray-200 py-1.5 pr-2 pl-4 md:py-2 md:pr-4 md:pl-6">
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
        className={`grid size-11 shrink-0 place-items-center rounded-full text-gray-900 hover:bg-gray-100 disabled:opacity-40 ${FOCUS}`}
      >
        <CloseIcon />
      </button>
    </div>
  );
}
