import { useMemo, useState } from "react";
import type { BroadcastReport } from "../api/broadcasts";
import { comma, elapsed } from "../ui/format";

export function ViewerTrend({ report }: { report: BroadcastReport }) {
  const { trend, peak, durationMs } = report;
  const [cursor, setCursor] = useState<number | null>(null);
  const step = Math.max(1, Math.ceil((peak?.count ?? 0) / 4));
  const rows = Math.ceil((peak?.count ?? 0) / step);
  const max = step * rows;
  // 인원이 바뀐 순간부터 다음 기록까지 같은 수를 유지한다. 커서를 옮길 때는 경로를 다시 만들지 않는다.
  const line = useMemo(() => {
    if (!durationMs || !max) return "";
    const changes = trend.map(
      (p) =>
        `H${(100 * p.offsetMs) / durationMs}V${100 - (100 * p.count) / max}`,
    );
    return "M0 100" + changes.join("") + "H100";
  }, [durationMs, max, trend]);
  if (!peak || !trend.length || !durationMs)
    return (
      <p className="grid h-44 place-items-center text-body-14 text-gray-500">
        동시 시청 기록 없음
      </p>
    );
  const at = cursor ?? peak.offsetMs;
  const count = trend.findLast((point) => point.offsetMs <= at)?.count ?? 0;
  const x = (ms: number) => (ms / durationMs) * 100;
  const y = (n: number) => 100 - (n / max) * 100;
  const left = x(at);
  const label =
    (cursor === null ? "최고 " : "") + comma(count) + "명 · " + elapsed(at);
  return (
    <div className="mt-12 mr-4 mb-8 ml-10">
      <div className="relative h-32 text-caption-12 tabular-nums sm:h-36">
        {Array.from({ length: rows + 1 }, (_, i) => (
          <div
            key={i}
            className="absolute inset-x-0 border-t border-dashed border-gray-200"
            style={{ top: y(i * step) + "%" }}
          >
            <span className="absolute right-full -translate-y-1/2 pr-2 text-gray-500">
              {comma(i * step)}
            </span>
          </div>
        ))}
        <svg
          aria-hidden="true"
          className="absolute inset-0 h-full w-full overflow-visible text-report"
          viewBox="0 0 100 100"
          preserveAspectRatio="none"
        >
          <defs>
            <linearGradient id="viewer-fill" x1="0" y1="0" x2="0" y2="1">
              <stop stopColor="currentColor" stopOpacity=".19" />
              <stop offset="1" stopColor="currentColor" stopOpacity=".015" />
            </linearGradient>
          </defs>
          <path d={line + "V100H0Z"} fill="url(#viewer-fill)" />
          <path
            d={line}
            fill="none"
            stroke="currentColor"
            strokeWidth="2"
            vectorEffect="non-scaling-stroke"
          />
        </svg>
        {[0, 1, 2, 3, 4].map((i) => (
          <span
            key={i}
            className={`absolute top-full mt-2 -translate-x-1/2 text-gray-500 ${i % 2 ? "hidden sm:block" : ""}`}
            style={{ left: i * 25 + "%" }}
          >
            {elapsed((durationMs * i) / 4)}
          </span>
        ))}
        <div
          className="absolute bottom-0 border-l border-dashed border-report"
          style={{ left: left + "%", top: y(count) + "%" }}
        >
          <span className="absolute size-3 -translate-x-1/2 -translate-y-1/2 rounded-full border-2 border-white bg-report" />
        </div>
        <span
          className="absolute -top-10 rounded-md border border-gray-200 bg-white px-2 py-1 font-bold whitespace-nowrap text-report shadow-sm"
          style={{
            left: `clamp(0px, calc(${left}% - 60px), max(0px, 100% - 120px))`,
          }}
        >
          {label}
        </span>
        <input
          type="range"
          aria-label="방송 시각별 동시 시청자 수"
          aria-valuetext={label}
          min={0}
          max={durationMs}
          step={1}
          value={at}
          className="absolute inset-0 h-full w-full cursor-crosshair appearance-none bg-transparent opacity-0 focus-visible:opacity-100 focus-visible:outline-2 focus-visible:outline-report [&::-webkit-slider-thumb]:appearance-none"
          onChange={(e) => setCursor(e.currentTarget.valueAsNumber)}
          onPointerMove={(e) => {
            if (e.pointerType === "mouse") {
              const rect = e.currentTarget.getBoundingClientRect();
              setCursor(
                Math.max(
                  0,
                  Math.min(
                    durationMs,
                    Math.round(
                      ((e.clientX - rect.left) / rect.width) * durationMs,
                    ),
                  ),
                ),
              );
            }
          }}
          onKeyDown={(e) => {
            if (e.key === "ArrowLeft" || e.key === "ArrowRight") {
              e.preventDefault();
              setCursor(
                Math.max(
                  0,
                  Math.min(
                    durationMs,
                    at + (e.key === "ArrowLeft" ? -1000 : 1000),
                  ),
                ),
              );
            } else if (e.key === "Escape") setCursor(null);
          }}
          onPointerLeave={(event) => {
            if (event.pointerType === "mouse") setCursor(null);
          }}
          onBlur={() => setCursor(null)}
        />
      </div>
    </div>
  );
}
