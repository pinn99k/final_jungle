import { useState } from "react";
import type { LiveBroadcast } from "../api/broadcasts";
import { FOCUS } from "../ui/parts";
import { LiveCard } from "./LiveCard";

/** 컴퓨터에서 한 줄에 놓이는 수. */
const FIRST = 6;

/** 상품 위에 놓는 방송 한 줄. 상품이 멀리 밀리지 않게 컴퓨터에서는 한 줄만 먼저 보이고, 휴대폰에서는 옆으로 넘긴다. */
export function LiveRow({ broadcasts }: { broadcasts: LiveBroadcast[] }) {
  const [open, setOpen] = useState(false);
  return (
    <section aria-labelledby="live-row" className="mt-4 md:mt-6">
      <div className="flex min-h-11 items-center justify-between">
        <h2 id="live-row" className="flex gap-2 text-heading-20 font-bold">
          방송 중
          <span className="text-brand-600 tabular-nums">
            {broadcasts.length}
          </span>
        </h2>
        {broadcasts.length > FIRST && (
          <button
            type="button"
            aria-expanded={open}
            onClick={() => setOpen(!open)}
            className={`min-h-11 rounded-lg px-3 text-body-14 font-bold text-brand-600 max-lg:hidden ${FOCUS}`}
          >
            {open ? "접기" : "더 보기"}
          </button>
        )}
      </div>
      <ul className="-mx-4 flex gap-3 overflow-x-auto px-4 py-1 [scrollbar-width:none] md:max-lg:-mx-8 md:max-lg:px-8 lg:mx-0 lg:grid lg:grid-cols-6 lg:gap-x-4 lg:gap-y-6 lg:overflow-visible lg:px-0">
        {broadcasts.map((broadcast, index) => (
          <li
            key={broadcast.id}
            className={`shrink-0 max-lg:w-40 ${open || index < FIRST ? "" : "lg:hidden"}`}
          >
            <LiveCard broadcast={broadcast} />
          </li>
        ))}
      </ul>
    </section>
  );
}
