import { useState } from "react";
import { demoPalette } from "./demoPalette";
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
      className={`flex min-h-0 min-w-0 flex-col overflow-hidden border-gray-200 bg-white wide:rounded-2xl wide:border ${expanded ? "narrow:flex-1" : "max-sm:landscape:self-start wide:self-start"}`}
    >
      <div className="flex min-h-12 shrink-0 items-center gap-2 border-y border-brand-400/35 bg-brand-50 px-4 wide:min-h-16 wide:border-t-0">
        <AiIcon className="size-6 text-brand-600" />
        <h2 className="text-title-16 font-extrabold text-brand-600">
          AI 타임라인
        </h2>
        <span className="text-caption-13 text-gray-500">
          {scenes.length}개 장면
        </span>
        <button
          type="button"
          aria-controls="demo-chapters"
          aria-expanded={expanded}
          onClick={() => setExpanded(!expanded)}
          className={`ml-auto flex min-h-11 min-w-11 items-center gap-1 text-body-14 font-bold text-brand-600 ${FOCUS}`}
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
        className="min-h-0 flex-1 divide-y divide-gray-200 overflow-y-auto overscroll-contain"
      >
        {demoChapters.map(({ product, topics }) => (
          <details
            data-palette={demoPalette(product)}
            key={product.name}
            open
            className="group"
          >
            <summary
              className={`sticky top-0 z-10 [@media(max-height:380px)]:static flex min-h-14 cursor-pointer list-none items-center gap-2.5 bg-white px-4 max-sm:landscape:px-2 text-body-15 font-extrabold hover:bg-gray-50 border-b border-gray-100 wide:min-h-17 wide:text-title-16 focus-visible:-outline-offset-2! [&::-webkit-details-marker]:hidden ${FOCUS}`}
            >
              <img
                src={product.image}
                className="size-10 rounded-xl object-cover ring-1 ring-gray-900/5 max-sm:landscape:hidden"
                alt=""
              />
              {product.name}
              <span className="ml-auto text-caption-12 font-bold photo-label">
                주제 {topics.length}개
              </span>
              <NextIcon className="size-4 rotate-90 group-open:-rotate-90 motion-safe:transition-transform" />
            </summary>
            <ul className="divide-y divide-gray-100 px-4">
              {topics.map(([topic, times]) => (
                <li
                  key={topic}
                  className="flex min-h-14 items-center justify-between gap-2 py-1"
                >
                  <span
                    className={`min-w-0 text-body-15 break-keep wrap-anywhere ${active && times.includes(active) ? "font-extrabold text-brand-600" : ""}`}
                  >
                    {topic}
                  </span>
                  <div className="flex max-w-[70%] flex-wrap justify-end gap-1.5">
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
                          className={`inline-flex min-h-11 min-w-19 scroll-mt-20 items-center justify-center gap-1 rounded-xl text-body-14 font-bold motion-safe:transition-colors tabular-nums disabled:opacity-50 ${active === row ? "bg-brand-600 text-white" : "photo-facts photo-label hover:ring-1 hover:ring-brand-400"} ${FOCUS}`}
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
        <p className="border-t border-gray-200 bg-gray-50 px-4 py-2 text-caption-12 text-gray-500">
          AI가 미리 찾은 장면이에요. 실제 설명과 다를 수 있어요.
        </p>
      )}
    </aside>
  );
}
