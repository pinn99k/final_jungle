import { useId, useState } from "react";
import type { BroadcastSummary } from "../api/broadcasts";
import { comma } from "../ui/format";
import { NextIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import { LiveCard } from "./LiveCard";

/** 컴퓨터에서 한 줄에 놓이는 수. */
const FIRST = 6;

/** 상품 위에 놓는 방송 한 줄. 상품이 멀리 밀리지 않게 컴퓨터에서는 한 줄만 먼저 보이고, 휴대폰에서는 옆으로 넘긴다. */
export function LiveRow({
  title,
  broadcasts,
}: {
  /** 없으면 방송 중인 방송이다. */
  title?: string;
  broadcasts: BroadcastSummary[];
}) {
  const id = useId();
  const [open, setOpen] = useState(false);
  return (
    <section aria-labelledby={id} className="mt-6 md:mt-8">
      <div className="flex min-h-11 items-center justify-between">
        <h2
          id={id}
          className="flex gap-2 text-heading-20 font-extrabold md:text-heading-24"
        >
          {title ?? "방송 중"}
          <span
            className={`tabular-nums ${title ? "text-gray-500" : "text-signal"}`}
          >
            {comma(broadcasts.length)}
          </span>
        </h2>
        {broadcasts.length > FIRST && (
          <button
            type="button"
            aria-expanded={open}
            aria-controls={`${id}-list`}
            onClick={() => setOpen(!open)}
            className={`flex min-h-11 items-center gap-1 rounded-lg px-3 text-body-14 font-bold text-brand-600 hover:bg-brand-50 motion-safe:transition-colors max-lg:hidden ${FOCUS}`}
          >
            {open ? "접기" : "더 보기"}
            <NextIcon
              className={`size-4 ${open ? "-rotate-90" : "rotate-90"}`}
            />
          </button>
        )}
      </div>
      <ul
        id={`${id}-list`}
        className="-mx-4 mt-2 flex snap-x snap-proximity scroll-px-4 gap-3 overflow-x-auto overscroll-x-contain px-4 py-1 [scrollbar-width:none] md:max-lg:-mx-8 md:max-lg:scroll-px-8 md:max-lg:px-8 lg:mx-0 lg:grid lg:grid-cols-6 lg:gap-x-4 lg:gap-y-6 lg:overflow-visible lg:px-0"
      >
        {broadcasts.map((broadcast, index) => (
          <li
            key={broadcast.id}
            className={`shrink-0 snap-start max-lg:w-40 ${open || index < FIRST ? "" : "lg:hidden"}`}
          >
            <LiveCard broadcast={broadcast} />
          </li>
        ))}
      </ul>
    </section>
  );
}
