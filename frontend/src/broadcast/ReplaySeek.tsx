import { useState, useMemo, type PointerEvent } from "react";
import type { BroadcastProduct, Timeline } from "../api/broadcasts";
import { elapsed } from "../ui/format";

export type ReplayGuide = {
  offsetMs: number;
  productId: number | null;
  marks: Timeline["marks"];
  products: BroadcastProduct[];
  startedAt: string | null;
  initial?: number;
  remember: (position: number) => void;
  undo?: { at: number; go: () => void };
};

export function ReplaySeek({
  guide,
  time,
  seek,
}: {
  guide?: ReplayGuide;
  time: { position: number; duration: number };
  seek: (n: number) => void;
}) {
  const [preview, show] = useState<number>();
  const { position, duration } = time;
  const { products, marks, offsetMs = 0, productId } = guide ?? {};
  const points = useMemo(() => {
    const points: { at: number; product: BroadcastProduct }[] = [];
    const byId = new Map(products?.map((p) => [p.id, p]));
    const first = productId && byId.get(productId);
    if (first) points.push({ at: 0, product: first });
    for (const mark of [...(marks ?? [])].sort(
      (a, b) => a.offsetMs - b.offsetMs,
    )) {
      const at = (mark.offsetMs - offsetMs) / 1000;
      const product = byId.get(mark.productId);
      if (
        !product ||
        at < 0 ||
        at >= duration ||
        points.at(-1)?.product.id === mark.productId
      )
        continue;
      points.push({ at, product });
    }
    return points;
  }, [products, marks, offsetMs, productId, duration]);
  function hover(e: PointerEvent<HTMLInputElement>) {
    const box = e.currentTarget.getBoundingClientRect();
    show(Math.min(1, Math.max(0, (e.clientX - box.left) / box.width)));
  }
  const when = (preview ?? 0) * duration;
  const active = points.findLast((p) => p.at <= when)?.product;
  const label = elapsed(position * 1000) + " / " + elapsed(duration * 1000);
  return (
    <div className="player-seek">
      <div className="relative flex min-w-0 flex-1">
        <input
          aria-label="재생 위치"
          aria-valuetext={label}
          type="range"
          min={0}
          max={duration}
          value={position}
          step="0.1"
          onChange={(e) => seek(e.target.valueAsNumber)}
          onPointerMove={hover}
          onPointerDown={hover}
          onPointerLeave={() => show(undefined)}
          onPointerUp={() => show(undefined)}
          onPointerCancel={() => show(undefined)}
          onBlur={() => show(undefined)}
        />
        {points.map(
          ({ at, product }) =>
            at > 0 && (
              <i
                aria-hidden
                key={at + "-" + product.id}
                style={{ left: (at / duration) * 100 + "%" }}
                className="pointer-events-none absolute top-1/2 h-3 w-0.5 -translate-y-1/2 rounded-full bg-white shadow-sm"
              />
            ),
        )}
        {preview !== undefined && (
          <div
            aria-hidden
            className="seek-preview pointer-events-none absolute bottom-full z-10 flex min-h-11 max-w-full -translate-x-1/2 items-center gap-2 rounded-xl bg-video/95 p-2 text-white"
            style={{
              left:
                "clamp(min(50%,6rem)," +
                preview * 100 +
                "%,max(50%,100% - 6rem))",
              width: "12rem",
            }}
          >
            {active?.imageUrl && (
              <img
                alt=""
                src={active.imageUrl}
                className="size-10 rounded-lg object-cover"
              />
            )}
            <div className="min-w-0">
              <span className="tabular-nums text-brand-400">
                {elapsed(when * 1000)}
              </span>
              {active && <p className="truncate">{active.name}</p>}
            </div>
          </div>
        )}
      </div>
      <span>{label}</span>
    </div>
  );
}
