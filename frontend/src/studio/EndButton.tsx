import { useQuery } from "@tanstack/react-query";
import { liveMetricsQuery, metricsUnavailable } from "../api/queries";
import { won, comma, elapsed } from "../ui/format";
import { useNow } from "../ui/useNow";
import { useRef, useState } from "react";
import { Button } from "../ui/parts";

type SummaryProps = { id: number; startedAt: string | null };
function EndSummary({ id, startedAt }: SummaryProps) {
  const now = useNow();
  const { data, error, isFetchedAfterMount, isStale } = useQuery(
    liveMetricsQuery(id),
  );
  const values =
    isFetchedAfterMount && !metricsUnavailable(error) ? data : undefined;
  const stats = [
    [
      "방송 시간",
      startedAt && elapsed(Math.max(0, now - Date.parse(startedAt))),
    ],
    ["주문 건수", values && comma(values.orderCount) + "건"],
    ["판매 금액", values && won(values.salesAmount)],
  ];
  return (
    <div className="mb-5 rounded-xl bg-gray-50 px-4 py-3">
      <dl className="space-y-2 text-body-14">
        {stats.map(([label, value]) => (
          <div
            key={label}
            className="flex items-baseline justify-between gap-2"
          >
            <dt className="shrink-0 text-gray-500">{label}</dt>
            <dd className="text-right font-bold tabular-nums wrap-anywhere">
              {value ?? "—"}
            </dd>
          </div>
        ))}
      </dl>
      {(!values || isStale || error) && (
        <p className="mt-2 text-caption-13 text-gray-500" role="status">
          {values
            ? "마지막으로 확인한 실적이에요."
            : error
              ? "실적을 불러오지 못했어요."
              : "실적을 확인하고 있어요."}
        </p>
      )}
    </div>
  );
}

/** 방송 끝내기. 되돌릴 수 없어 한 번 더 묻는다. 묻는 동안에도 화면이 밀리지 않게 대화 상자로 띄운다. */
export function EndButton({
  busy,
  onEnd,
  id,
  startedAt,
}: SummaryProps & {
  busy: boolean;
  onEnd: () => void;
}) {
  const [open, setOpen] = useState(false);
  const dialog = useRef<HTMLDialogElement>(null);
  return (
    <>
      <Button
        tone="danger"
        className="min-w-24 shrink-0 px-3! lg:min-w-30"
        disabled={busy}
        onClick={() => {
          dialog.current?.showModal();
          setOpen(true);
        }}
      >
        {busy ? "끝내는 중" : "방송 끝내기"}
      </Button>
      <dialog
        ref={dialog}
        onClose={() => setOpen(false)}
        aria-labelledby="end-title"
        aria-describedby="end-description"
        onClick={({ target, currentTarget }) =>
          target === currentTarget && currentTarget.close()
        }
        className="m-auto w-[calc(100%-2rem)] max-w-120 rounded-2xl bg-white text-gray-900 shadow-float backdrop:bg-gray-900/35"
      >
        <div className="p-6">
          <h2 id="end-title" className="mb-2 text-heading-20 font-extrabold">
            방송을 끝낼까요?
          </h2>
          <p
            id="end-description"
            className="mb-6 text-body-15 leading-relaxed break-keep text-gray-500"
          >
            끝난 방송은 다시 켤 수 없어요. 시청 중인 영상은 멈추고, 주문하던
            사람은 구매를 마칠 수 있어요.
          </p>
          {open && <EndSummary id={id} startedAt={startedAt} />}
          <div className="flex flex-wrap justify-end gap-2 max-sm:[&>button]:grow">
            <Button tone="plain" onClick={() => dialog.current?.close()}>
              계속 방송하기
            </Button>
            <Button
              tone="danger"
              disabled={busy}
              onClick={() => {
                dialog.current?.close();
                onEnd();
              }}
            >
              끝내기
            </Button>
          </div>
        </div>
      </dialog>
    </>
  );
}
