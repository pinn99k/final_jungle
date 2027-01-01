import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect } from "react";
import type { BroadcastStatus } from "../api/broadcasts";
import {
  broadcastQuery,
  liveMetricsQuery,
  metricsUnavailable,
} from "../api/queries";
import { comma, won } from "../ui/format";

type Props = {
  id: number;
  status: BroadcastStatus;
  monitoring: boolean;
  viewerCount: number | undefined;
};

export function LiveMetricsRow({ id, status, monitoring, viewerCount }: Props) {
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
  // 진행자는 영상 위와 같은 집계를 쓰고, 위탁 기업은 기존 실적 조회를 유지한다.
  const viewers = monitoring ? values?.viewerCount : viewerCount;
  const items = [
    [
      "현재 시청자",
      live && !hidden && viewers !== undefined
        ? comma(viewers) + "명"
        : undefined,
    ],
    ["좋아요", values && comma(values.likeCount) + "개"],
    ["주문 건수", values && comma(values.orderCount) + "건"],
    ["판매 금액", values && won(values.salesAmount)],
  ] as const;

  let message = "";
  if (status === "SCHEDULED") message = "방송이 시작되면 실적이 표시돼요.";
  else if (status === "ENDED" || ended)
    message = "방송 실적은 리포트에서 볼 수 있어요.";
  else if (hidden) message = "실적을 볼 권한이 없어요.";
  else if (error || (values && isStale))
    message = values
      ? "갱신이 늦어져 이전 수치를 표시하고 있어요."
      : "실적을 다시 불러오는 중이에요.";
  else if (!values) message = "실적을 불러오는 중";

  return (
    <section
      aria-label="방송 중 실적"
      className="studio-metrics @container px-4"
    >
      <dl className="grid grid-cols-[2fr_3fr] gap-px overflow-hidden rounded-xl border border-gray-200 bg-gray-200 @min-[36rem]:grid-cols-[1fr_1fr_1fr_1.6fr]">
        {items.map(([label, value]) => (
          <div
            key={label}
            className="min-w-0 bg-gray-50 px-2 py-1 @min-[22rem]:px-3 @min-[56rem]:flex @min-[56rem]:items-center @min-[56rem]:gap-2 @min-[56rem]:px-4 @min-[56rem]:py-2"
          >
            <dt className="shrink-0 text-caption-13 font-medium text-gray-500">
              {label}
            </dt>
            <dd
              className={`@container flex min-h-8 flex-1 items-center font-extrabold tabular-nums wrap-anywhere @min-[56rem]:justify-end ${value ? "" : "text-gray-500"}`}
            >
              <span
                className={
                  value && value.length > 13
                    ? "text-caption-13 @min-[12rem]:text-title-16"
                    : value && value.length > 7
                      ? "text-caption-13 @min-[7rem]:text-title-16 @min-[9rem]:text-heading-20 @min-[12rem]:text-heading-24"
                      : "text-heading-24"
                }
              >
                {value ?? "—"}
              </span>
            </dd>
          </div>
        ))}
      </dl>
      <p
        role="status"
        className={`min-h-5 text-caption-13 leading-5 lg:min-h-6 lg:leading-6 ${live && error && !ended ? "text-warning" : "text-gray-500"}`}
      >
        {message}
      </p>
    </section>
  );
}
