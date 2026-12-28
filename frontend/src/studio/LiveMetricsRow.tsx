import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect } from "react";
import type { BroadcastStatus } from "../api/broadcasts";
import {
  broadcastQuery,
  liveMetricsQuery,
  metricsUnavailable,
} from "../api/queries";
import { comma, won } from "../ui/format";

type Props = { id: number; status: BroadcastStatus };

export function LiveMetricsRow({ id, status }: Props) {
  const queries = useQueryClient();
  const live = status === "LIVE";
  const { data, error, isFetchedAfterMount, isStale } = useQuery({
    ...liveMetricsQuery(id),
    enabled: live,
  });
  const ended = error?.code === "INVALID_STATE";
  useEffect(() => {
    // 종료 소식을 놓쳤으면 방송 상세에서 종료 이유까지 다시 읽는다.
    if (live && ended) void queries.invalidateQueries(broadcastQuery(id));
  }, [queries, id, live, ended]);

  const hidden = metricsUnavailable(error);
  const values = live && isFetchedAfterMount && !hidden ? data : undefined;
  const items = [
    ["현재 시청자", values && comma(values.viewerCount) + "명"],
    ["좋아요", values && comma(values.likeCount) + "개"],
    ["주문 건수", values && comma(values.orderCount) + "건"],
    ["판매 금액", values && won(values.salesAmount)],
  ] as const;

  let message = "";
  if (status === "SCHEDULED") message = "방송이 시작되면 실적이 표시돼요.";
  else if (status === "ENDED" || ended) message = "방송이 끝났어요.";
  else if (hidden) message = "실적을 볼 권한이 없어요.";
  else if (error || (values && isStale))
    message = values
      ? "갱신이 늦어져 이전 수치를 표시하고 있어요."
      : "실적을 다시 불러오는 중이에요.";
  else if (!values) message = "실적을 불러오는 중";

  return (
    <section aria-label="방송 중 실적" className="@container px-4 pt-2">
      <dl className="grid grid-cols-[2fr_3fr] gap-px overflow-hidden rounded-xl border border-dark-line bg-dark-line @min-[36rem]:grid-cols-[1fr_1fr_1fr_1.6fr]">
        {items.map(([label, value]) => (
          <div key={label} className="min-w-0 bg-dark-bg px-3 py-2">
            <dt className="text-caption-13 text-dark-muted">{label}</dt>
            <dd className="flex min-h-8 items-center font-bold tabular-nums wrap-anywhere">
              <span
                className={
                  value && value.length > 11
                    ? "text-title-16 @min-[48rem]:text-heading-24"
                    : "text-heading-24"
                }
              >
                {value ?? "—"}
              </span>
            </dd>
          </div>
        ))}
      </dl>
      <p role="status" className="min-h-5 text-caption-13 text-dark-muted">
        {message}
      </p>
    </section>
  );
}
