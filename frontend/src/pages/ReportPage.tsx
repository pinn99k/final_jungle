import { useQuery } from "@tanstack/react-query";
import type { BroadcastReport } from "../api/broadcasts";
import { broadcastQuery, broadcastReportQuery } from "../api/queries";
import { LoginLink } from "../auth/LoginLink";
import { won } from "../ui/format";
import { Missing, Notice, PageTitle } from "../ui/parts";

const END_REASON: Record<BroadcastReport["endReason"], string> = {
  HOST: "쇼호스트 종료",
  OPERATOR: "운영자 종료",
  PROFANITY: "위험 발언으로 종료",
  TIME_LIMIT: "최대 방송 시간 초과",
};

const MISSING_METRICS = [
  "동시 시청자 최고점",
  "상품 누름",
  "장면 보기",
  "AI 답변",
  "가린 채팅",
  "위험 발언",
];

export function ReportPage({ id }: { id: number }) {
  const {
    data: report,
    error,
    refetch,
    isFetchedAfterMount,
  } = useQuery(broadcastReportQuery(id));
  const { data: broadcast } = useQuery({
    ...broadcastQuery(id),
    enabled: isFetchedAfterMount && !error && !!report,
  });

  if (error?.code === "UNAUTHORIZED") {
    return (
      <>
        <Notice>로그인해야 리포트를 볼 수 있어요.</Notice>
        <LoginLink />
      </>
    );
  }
  if (error?.code === "FORBIDDEN") {
    return <Notice>리포트를 볼 권한이 없어요.</Notice>;
  }
  if (error?.code === "NOT_FOUND") {
    return <Missing>방송을 찾을 수 없어요.</Missing>;
  }
  if (error) return <Notice onRetry={refetch}>{error.message}</Notice>;
  if (!isFetchedAfterMount || !report) return <Notice>불러오는 중</Notice>;

  const summary = [
    {
      label: "입장",
      value:
        report.visitorCount === null
          ? "기록 없음"
          : `${report.visitorCount.toLocaleString("ko-KR")}명`,
    },
    { label: "구매", value: `${report.orderCount.toLocaleString("ko-KR")}건` },
    { label: "판매 금액", value: won(report.salesAmount) },
    { label: "종료 이유", value: END_REASON[report.endReason] },
  ];
  return (
    <>
      <PageTitle>방송 리포트{broadcast && ` · ${broadcast.title}`}</PageTitle>
      <dl className="grid gap-3 sm:grid-cols-2">
        {summary.map(({ label, value }) => (
          <div
            key={label}
            className="rounded-lg border border-neutral-200 bg-white p-4"
          >
            <dt className="text-sm text-neutral-600">{label}</dt>
            <dd className="mt-1 text-xl font-bold wrap-anywhere">{value}</dd>
          </div>
        ))}
      </dl>
      <dl className="mt-4 divide-y divide-neutral-200">
        {MISSING_METRICS.map((label) => (
          <div key={label} className="flex justify-between gap-3 py-3 text-sm">
            <dt>{label}</dt>
            <dd className="text-neutral-600">기록 없음</dd>
          </div>
        ))}
      </dl>
    </>
  );
}
