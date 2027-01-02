import { useCallback, useMemo, useState } from "react";
import type { BroadcastReport } from "../api/broadcasts";
import { comma, elapsed, elapsedRange } from "../ui/format";
import { FOCUS } from "../ui/parts";
import { ReportScene } from "./ReportScene";
import { reportTrend, trendAxis, viewersAt } from "./reportTrend";

// 두 단위의 0과 가로 눈금은 맞추고, 눈금 하나당 인원과 주문 수는 따로 정한다.
function scale(max: number) {
  const step = Math.ceil(max / 4);
  return {
    step,
    y: (n: number) => 100 - (n * 25) / (step || 1),
  };
}

const rows = [0, 1, 2, 3, 4];

function tickVisibility(tick: number) {
  if (tick === 0 || tick === 100) return "";
  return tick === 50 ? "hidden @min-[6rem]:block" : "hidden @min-[18rem]:block";
}

function Axis({ step, unit }: { step: number | null; unit: "명" | "건" }) {
  return (
    <div
      aria-hidden="true"
      className={`flex min-w-10 shrink-0 flex-col-reverse justify-between text-caption-12 whitespace-nowrap ${unit === "명" ? "items-end pr-2 text-report-viewers" : "items-start pl-2 text-report-orders-axis"}`}
    >
      {step !== null &&
        (step ? rows : [0]).map((row) => (
          <span key={row} className="flex h-0 items-center">
            {comma(row * step)}
            {unit}
          </span>
        ))}
    </div>
  );
}

function Marker() {
  return (
    <svg
      aria-hidden="true"
      className="size-2 shrink-0 fill-current"
      viewBox="0 0 12 12"
    >
      <path d="M0 2h12L6 11z" />
    </svg>
  );
}

// 커서가 움직여도 눈금과 구간 최고선, 소개 위치는 바뀌지 않는다.
function plotData(
  report: BroadcastReport,
  intervals: ReturnType<typeof reportTrend>["intervals"],
  plotWidth: number,
) {
  const { x, timeAt } = trendAxis(intervals, plotWidth);
  // 좁은 화면에서 계단 양쪽의 테두리가 가운데 주문 막대를 덮지 않게 한다.
  const slotWidth = intervals.length
    ? (plotWidth * x(intervals[0].endMs)) / 100
    : 0;
  const outline = Math.min(6, Math.max(1.25, slotWidth / 2));
  const orders = scale(Math.max(0, ...intervals.map((i) => i.orderCount)));
  const audience = scale(report.peak?.count ?? 0);
  const line = intervals
    .map(
      (i, index) =>
        (index === 0 ? "M0 " : "V") +
        audience.y(i.peakCount ?? 0) +
        "H" +
        x(i.endMs),
    )
    .join("");
  const markers = intervals.flatMap((i) =>
    i.introductions.map((intro) => x(intro.offsetMs)),
  );
  return { x, timeAt, orders, audience, line, markers, outline };
}

export function ViewerTrend({
  id,
  report,
}: {
  id: number;
  report: BroadcastReport;
}) {
  const { trend, peak, durationMs } = report;
  const [minutes, setMinutes] = useState<1 | 5>(1);
  const [cursor, setCursor] = useState<number | null>(null);
  const [preview, setPreview] = useState<number | null>(null);
  const [plotWidth, setPlotWidth] = useState(0);
  const measure = useCallback((node: HTMLDivElement) => {
    const observer = new ResizeObserver(([entry]) =>
      setPlotWidth(entry.contentRect.width),
    );
    observer.observe(node);
    return () => observer.disconnect();
  }, []);
  const { intervals, intervalAt, afterEndOrders } = useMemo(
    () => reportTrend(report, minutes),
    [report, minutes],
  );
  const { x, timeAt, orders, audience, line, markers, outline } = useMemo(
    () => plotData(report, intervals, plotWidth),
    [report, intervals, plotWidth],
  );
  const selected = cursor ?? peak?.offsetMs ?? 0;
  const at = preview ?? selected;
  const active = intervalAt(at);
  const title = (
    <h2 className="text-heading-20 font-bold md:text-heading-24">
      시청자·주문 추이
    </h2>
  );
  const totals = (
    <p className="mt-4 text-caption-13 text-gray-500">
      방송 중 주문 {comma(report.orderCount - afterEndOrders)}건 · 종료 후 주문{" "}
      {comma(afterEndOrders)}건
    </p>
  );
  if (!active) {
    return (
      <>
        {title}
        <p className="mt-4 text-body-14 text-gray-500">
          방송 시간이 짧아 추이를 표시할 수 없어요.
        </p>
        {totals}
      </>
    );
  }

  const range = elapsedRange(active.startMs, active.endMs);
  const exact = active.peakCount === null ? null : viewersAt(trend, at);
  const instant =
    (at === peak?.offsetMs ? "첫 최고점 " : "") +
    elapsed(at) +
    (exact === null ? "" : " · " + comma(exact) + "명");
  const highest =
    active.peakCount === null ? "기록 없음" : comma(active.peakCount) + "명";
  const purchases = comma(active.orderCount) + "건";
  const { introductions } = active;
  const label = [
    instant,
    range,
    "최고 동시 시청자 " + highest,
    "주문 " + purchases,
    ...introductions.map(
      (i) => "상품 소개 시작 " + elapsed(i.offsetMs) + " " + i.productName,
    ),
  ].join(", ");
  function select(ms: number) {
    setPreview(null);
    setCursor(Math.max(0, Math.min(durationMs, ms)));
  }
  const ticks =
    durationMs < 1000
      ? [0]
      : durationMs < 4000
        ? [0, 100]
        : [0, 25, 50, 75, 100];

  return (
    <div className="@container text-body-14 tabular-nums">
      <div className="flex flex-wrap items-center justify-between gap-2">
        {title}
        <div role="group" aria-label="집계 단위" className="trend-scale">
          {([1, 5] as const).map((m) => (
            <button
              key={m}
              type="button"
              aria-pressed={minutes === m}
              className={`min-h-11 min-w-14 px-3 motion-safe:transition-colors ${FOCUS}`}
              onClick={() => setMinutes(m)}
            >
              {m}분
            </button>
          ))}
        </div>
      </div>
      <div className="trend-reading">
        <div
          className={`flex flex-col justify-between gap-x-3 gap-y-1 py-2 text-caption-13 text-gray-500 ${durationMs >= 3_600_000 ? "@min-[26rem]:flex-row" : "@min-[21rem]:flex-row"}`}
        >
          <span>
            선택 구간 <strong>{range}</strong>
          </span>
          {exact !== null && (
            <span className="inline-flex items-center gap-2">
              <span
                aria-hidden="true"
                className="size-2 rounded-full bg-report-viewers"
              />
              {at === peak?.offsetMs
                ? instant
                : elapsed(at) + " 기준 " + comma(exact) + "명"}
            </span>
          )}
        </div>
        <dl className="grid grid-cols-2 gap-x-3">
          <div className="flex min-w-0 flex-col justify-between gap-x-3 gap-y-1 @min-[32rem]:flex-row @min-[32rem]:items-center @min-[32rem]:justify-start">
            <dt className="flex items-center gap-2 text-caption-13 break-keep wrap-anywhere text-gray-900 @max-[12rem]:flex-wrap">
              <svg
                aria-hidden="true"
                className="size-4 shrink-0"
                viewBox="0 0 16 16"
              >
                <path
                  d="M0 11H8V5H16"
                  strokeWidth="3"
                  fill="none"
                  className="stroke-report-viewers"
                />
              </svg>
              최고 동시 시청자
            </dt>
            <dd
              className={
                exact === null
                  ? "mt-1 text-body-14 text-gray-500"
                  : "mt-1 text-heading-24 font-bold wrap-anywhere"
              }
            >
              {highest}
            </dd>
          </div>
          <div className="flex min-w-0 flex-col justify-between gap-x-3 gap-y-1 @min-[32rem]:flex-row @min-[32rem]:items-center @min-[32rem]:justify-start">
            <dt className="flex items-center gap-2 text-caption-13 break-keep wrap-anywhere text-gray-900 @max-[12rem]:flex-wrap">
              <span
                aria-hidden="true"
                className="mx-0.5 h-3 w-2.5 shrink-0 rounded-xs bg-report-orders"
              />
              전체 상품 주문
            </dt>
            <dd className="mt-1 text-heading-24 font-bold wrap-anywhere">
              {purchases}
            </dd>
          </div>
        </dl>
      </div>
      <div className="mt-4 mb-4 pt-4 pb-7 has-focus-visible:outline-2 has-focus-visible:outline-offset-2 has-focus-visible:outline-gray-900">
        <div className="flex h-48 sm:h-60">
          <Axis step={exact === null ? null : audience.step} unit="명" />
          <div ref={measure} className="relative @container min-w-0 flex-1">
            <div aria-hidden="true" className="absolute inset-0">
              {intervals.length > 1 && (
                <div
                  className="absolute inset-y-0 bg-brand-50"
                  style={{
                    left: x(active.startMs) + "%",
                    width: x(active.endMs) - x(active.startMs) + "%",
                  }}
                />
              )}
              {rows.map((row) => (
                <div
                  key={row}
                  className="absolute inset-x-0 border-t border-gray-200"
                  style={{ bottom: row * 25 + "%" }}
                />
              ))}
              {exact === null && orders.step === 0 && (
                <span className="absolute inset-0 grid place-items-center text-caption-13">
                  <span className="bg-white px-2">방송 중 주문이 없어요.</span>
                </span>
              )}
              {intervals.map(
                (i) =>
                  i.orderCount > 0 && (
                    <div
                      key={i.startMs}
                      className="absolute bottom-0 min-h-px max-w-16 rounded-t-xs min-w-px -translate-x-1/2 bg-report-orders"
                      style={{
                        left: x((i.startMs + i.endMs) / 2) + "%",
                        width: (x(i.endMs) - x(i.startMs)) * 0.65 + "%",
                        top: orders.y(i.orderCount) + "%",
                      }}
                    />
                  ),
              )}
              <span
                className="absolute inset-y-0 border-l border-gray-300"
                style={{ left: x(at) + "%" }}
              />
              {exact !== null && (
                <>
                  <svg
                    className="absolute inset-0 h-full w-full overflow-visible"
                    viewBox="0 0 100 100"
                    preserveAspectRatio="none"
                    fill="none"
                  >
                    {/* 막대와 맞닿아도 계단선의 경계가 보이도록 흰 선을 먼저 그린다. */}
                    <path
                      d={line}
                      className="stroke-white"
                      strokeWidth={outline}
                      vectorEffect="non-scaling-stroke"
                    />
                    <path
                      d={line}
                      className="stroke-report-viewers"
                      strokeWidth={Math.min(3, Math.max(1, outline * 0.75))}
                      vectorEffect="non-scaling-stroke"
                    />
                  </svg>
                  <span
                    className="absolute size-3 -translate-x-1/2 -translate-y-1/2 rounded-full border-2 border-white bg-report-viewers"
                    style={{ left: x(at) + "%", top: audience.y(exact) + "%" }}
                  />
                </>
              )}
              {markers.map((left, index) => (
                <span
                  key={index}
                  className="absolute -top-4 -translate-x-1/2"
                  style={{ left: left + "%" }}
                >
                  <Marker />
                </span>
              ))}
              {ticks.map((tick) => (
                <span
                  key={tick}
                  className={`absolute top-full mt-2 -translate-x-1/2 text-caption-12 whitespace-nowrap text-gray-500 ${tickVisibility(tick)}`}
                  style={{ left: x((durationMs * tick) / 100) + "%" }}
                >
                  {elapsed((durationMs * tick) / 100)}
                </span>
              ))}
            </div>
            <input
              type="range"
              aria-label="방송 시각별 시청자와 모든 상품의 주문, 상품 소개"
              aria-valuetext={label}
              min={0}
              max={durationMs}
              step={1}
              value={at}
              className="absolute inset-x-0 -top-4 h-[calc(100%+1rem)] w-full cursor-crosshair appearance-none opacity-0 [&::-webkit-slider-thumb]:w-0 [&::-webkit-slider-thumb]:appearance-none"
              onChange={(e) =>
                select(timeAt(e.currentTarget.valueAsNumber / durationMs))
              }
              onPointerDown={() => select(at)}
              onPointerMove={(e) => {
                if (e.pointerType !== "mouse" || e.buttons) return;
                const rect = e.currentTarget.getBoundingClientRect();
                setPreview(
                  Math.max(
                    0,
                    Math.min(
                      durationMs,
                      timeAt((e.clientX - rect.left) / rect.width),
                    ),
                  ),
                );
              }}
              onKeyDown={(e) => {
                if (e.key === "Escape") {
                  setPreview(null);
                  setCursor(null);
                }
                if (e.key === "ArrowLeft" || e.key === "ArrowRight") {
                  e.preventDefault();
                  select(at + (e.key === "ArrowLeft" ? -1000 : 1000));
                }
                if (e.key === "ArrowUp" || e.key === "ArrowDown") {
                  e.preventDefault();
                  select(
                    at + (e.key === "ArrowUp" ? 1 : -1) * minutes * 60_000,
                  );
                }
              }}
              onPointerLeave={() => setPreview(null)}
            />
          </div>
          <Axis step={orders.step} unit="건" />
        </div>
      </div>
      <div className="flex flex-wrap items-baseline gap-x-4 gap-y-1 text-caption-13">
        <span className="inline-flex items-center gap-1 font-bold">
          <Marker />
          상품 소개 시작
        </span>
        {introductions.length ? (
          <ul className="grid min-w-0 flex-1 basis-40 gap-1 break-keep wrap-anywhere">
            {introductions.map((intro, i) => (
              <li
                key={i}
                className="grid grid-cols-[max-content_minmax(0,1fr)] items-baseline gap-2"
              >
                <span className="text-gray-500">{elapsed(intro.offsetMs)}</span>
                {intro.productName}
              </li>
            ))}
          </ul>
        ) : (
          <span className="text-gray-500">이 구간에는 없어요.</span>
        )}
      </div>
      <div className="flex flex-wrap items-baseline justify-between gap-x-4">
        {totals}
        <div className="mt-4">
          {report.endReason === "OPERATOR" ? (
            <p className="text-caption-13 text-gray-500">
              운영자가 종료해 다시보기를 볼 수 없어요.
            </p>
          ) : selected >= durationMs ? (
            <p className="text-caption-13 text-gray-500">
              장면을 보려면 방송 종료 전 시각을 골라 주세요.
            </p>
          ) : (
            <ReportScene id={id} atMs={selected} />
          )}
        </div>
      </div>
    </div>
  );
}
