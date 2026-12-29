import { useState } from "react";
import { elapsed } from "../ui/format";
import { AiIcon, NextIcon, PlayIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import { demoChapters, scenes, type Scene } from "./demoTimeline";

type Props = {
  active?: Scene;
  ready: boolean;
  onPick: (scene: Scene) => void;
};

export function TimelineChapters({ active, ready, onPick }: Props) {
  const [expanded, setExpanded] = useState(true);
  return (
    <aside
      aria-label="AI 타임라인"
      className={`flex min-h-0 min-w-0 flex-col overflow-hidden border-dark-line bg-dark-panel wide:rounded-xl wide:border ${expanded ? "narrow:flex-1" : "max-sm:landscape:self-start wide:self-start"}`}
    >
      <div className="flex min-h-12 shrink-0 items-center gap-2 border-y border-dark-line px-4 wide:min-h-16 wide:border-t-0">
        <AiIcon className="size-5 text-brand-400" />
        <h2 className="text-title-16 font-bold">AI 타임라인</h2>
        <span className="text-caption-13 text-dark-muted">
          {scenes.length}개 장면
        </span>
        <button
          type="button"
          aria-controls="demo-chapters"
          aria-expanded={expanded}
          onClick={() => setExpanded(!expanded)}
          className={`ml-auto flex min-h-11 min-w-11 items-center gap-1 text-body-14 ${FOCUS}`}
        >
          {expanded ? "접기" : "펼치기"}
          <NextIcon
            className={`size-4 ${expanded ? "-rotate-90" : "rotate-90"}`}
          />
        </button>
      </div>
      <div
        id="demo-chapters"
        hidden={!expanded}
        className="min-h-0 flex-1 divide-y divide-dark-line overflow-y-auto overscroll-contain"
      >
        {demoChapters.map(({ product, topics }) => (
          <details key={product.name} open className="group">
            <summary
              className={`sticky top-0 z-10 [@media(max-height:380px)]:static flex min-h-14 cursor-pointer list-none items-center gap-2 bg-dark-panel px-4 max-sm:landscape:px-2 text-title-16 font-bold hover:bg-dark-line [&::-webkit-details-marker]:hidden ${FOCUS}`}
            >
              <img
                src={product.image}
                className="size-9 rounded-lg object-cover max-sm:landscape:hidden"
                alt=""
              />
              {product.name}
              <span className="ml-auto text-caption-13 font-medium text-dark-muted">
                주제 {topics.length}개
              </span>
              <NextIcon className="size-4 rotate-90 group-open:-rotate-90" />
            </summary>
            <ul className="divide-y divide-dark-line px-4">
              {topics.map(([topic, times]) => (
                <li
                  key={topic}
                  className="flex min-h-14 items-center justify-between gap-2 py-1"
                >
                  <span
                    className={`min-w-0 text-body-15 break-keep wrap-anywhere ${active && times.includes(active) ? "font-bold text-brand-400" : ""}`}
                  >
                    {topic}
                  </span>
                  <div className="flex max-w-[68%] flex-wrap justify-end gap-1">
                    {times.map((row) => {
                      const stamp = elapsed(Math.round(row.at * 1000)).padStart(
                        5,
                        "0",
                      );
                      return (
                        <button
                          key={row.at}
                          type="button"
                          disabled={!ready}
                          onClick={() => onPick(row)}
                          aria-label={`${product.name} ${topic} ${stamp}부터 재생`}
                          aria-current={active === row ? "time" : undefined}
                          className={`inline-flex min-h-11 min-w-20 scroll-mt-16 items-center justify-center gap-1 rounded-lg text-body-14 font-semibold tabular-nums disabled:opacity-50 ${active === row ? "bg-brand-400 text-gray-900" : "bg-dark-line hover:bg-dark-placeholder"} ${FOCUS}`}
                        >
                          <PlayIcon className="size-4" />
                          {stamp}
                        </button>
                      );
                    })}
                  </div>
                </li>
              ))}
            </ul>
          </details>
        ))}
      </div>
      {expanded && (
        <p className="border-t border-dark-line px-4 py-2 text-caption-12 text-dark-muted">
          AI가 미리 찾은 장면이에요. 실제 설명과 다를 수 있어요.
        </p>
      )}
    </aside>
  );
}
