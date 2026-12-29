import { memo, useState } from "react";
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

// 재생 시간만 바뀔 때는 목차 전체를 다시 그릴 필요가 없다.
export const TimelineChapters = memo(function TimelineChapters({
  active,
  ready,
  onPick,
}: Props) {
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
        className="replay-chapters min-h-0 flex-1 divide-y divide-gray-200 overflow-y-auto overscroll-contain"
      >
        {demoChapters.map(({ product, topics }) => (
          <details
            data-palette={demoPalette(product)}
            key={product.name}
            open
            className="group"
          >
            <summary
              className={`sticky top-0 z-10 flex min-h-14 cursor-pointer list-none items-center gap-2 bg-white px-4 max-sm:landscape:px-2 text-body-15 font-extrabold hover:bg-gray-50 border-b border-gray-100 wide:min-h-16 wide:text-title-16 focus-visible:-outline-offset-2! [&::-webkit-details-marker]:hidden ${FOCUS}`}
            >
              <img
                src={product.image}
                className="size-10 shrink-0 rounded-lg object-cover ring-1 ring-gray-900/5 max-sm:landscape:hidden"
                alt=""
              />
              <span className="min-w-0 break-keep">{product.name}</span>
              {active?.product === product ? (
                <span className="ml-auto shrink-0 rounded-lg bg-brand-50 px-2 py-1 text-caption-12 font-extrabold text-brand-600">
                  현재 장면
                </span>
              ) : (
                <span className="ml-auto shrink-0 text-caption-12 font-bold photo-label">
                  주제 {topics.length}개
                </span>
              )}
              <NextIcon className="size-4 rotate-90 group-open:-rotate-90 motion-safe:transition-transform" />
            </summary>
            <ul className="divide-y divide-gray-100 px-4 max-sm:landscape:px-2">
              {topics.map(([topic, times]) => (
                <li
                  key={topic}
                  className="grid grid-cols-[min(30%,5.25rem)_minmax(0,1fr)] items-start gap-2 py-2"
                >
                  <span
                    className={`flex min-h-11 items-center text-body-14 break-keep wrap-anywhere ${active && times.includes(active) ? "font-extrabold text-brand-600" : "font-semibold"}`}
                  >
                    {topic}
                  </span>
                  <div className="grid grid-cols-[repeat(auto-fill,minmax(min(100%,4.75rem),1fr))] gap-2">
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
                          className={`inline-flex min-h-11 scroll-mt-20 items-center justify-center gap-1 rounded-lg text-body-14 font-bold tabular-nums disabled:opacity-50 ${active === row ? "bg-brand-500 text-gray-900" : "photo-facts photo-label enabled:hover:ring-1 enabled:hover:ring-brand-400"} ${FOCUS}`}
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
        <p className="border-t border-gray-200 bg-gray-50 px-4 py-2 text-caption-12 text-balance break-keep text-gray-500">
          AI가 미리 찾은 장면은 실제 설명과 다를 수 있어요.
        </p>
      )}
    </aside>
  );
});
