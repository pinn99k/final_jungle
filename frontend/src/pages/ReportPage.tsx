import { useQuery } from "@tanstack/react-query";
import type {
  BroadcastReport,
  EndReason,
  ReportEntry,
} from "../api/broadcasts";
import { broadcastQuery, broadcastReportQuery } from "../api/queries";
import { LoginLink } from "../auth/LoginLink";
import { elapsed, koreanTime, won } from "../ui/format";
import { Missing, Notice } from "../ui/parts";

const END_REASON: Record<EndReason, string> = {
  HOST: "쇼호스트 종료",
  OPERATOR: "운영자 종료",
  PROFANITY: "위험 발언으로 종료",
  TIME_LIMIT: "최대 방송 시간 초과",
};

const MISSING_METRICS = ["상품 누름", "장면 보기", "AI 답변", "위험 발언"];

function describe(entry: ReportEntry, reason: EndReason) {
  switch (entry.type) {
    case "STARTED":
      return "방송 시작";
    case "ENTERED":
      return "시청자 입장";
    case "PRODUCT_CHANGED":
      return entry.productName === null
        ? "상품 설명 종료"
        : `${entry.productName} 소개 시작`;
    case "PURCHASED":
      return (
        <span className="flex flex-wrap justify-between gap-x-3 font-semibold">
          <span>{entry.productName && `${entry.productName} `}구매</span>
          <span className="tabular-nums">{won(entry.amount)}</span>
        </span>
      );
    case "CHAT_BLOCKED":
      return <span className="text-danger">욕설 채팅 차단</span>;
    case "ENDED":
      return (
        <span className={reason === "PROFANITY" ? "text-danger" : undefined}>
          {reason === "TIME_LIMIT"
            ? "최대 방송 시간 초과로 종료"
            : END_REASON[reason]}
        </span>
      );
  }
}

function Timeline({ report }: { report: BroadcastReport }) {
  return (
    <section className="mt-8" aria-labelledby="timeline-heading">
      <h2 id="timeline-heading" className="mb-3 text-heading-20 font-bold">
        시간순 기록
      </h2>
      {report.timeline.length === 0 ? (
        <p className="text-body-15 text-gray-500">기록 없음</p>
      ) : (
        <ol className="divide-y divide-gray-200 border-y border-gray-200 text-body-15">
          {report.timeline.map((entry, index) => (
            <li
              key={index}
              className="grid min-h-13 grid-cols-[4.5rem_minmax(0,1fr)] items-center gap-4 py-3"
            >
              <span className="text-right text-body-14 text-gray-500 tabular-nums">
                {elapsed(entry.offsetMs)}
              </span>
              <div className="wrap-anywhere">
                {describe(entry, report.endReason)}
              </div>
            </li>
          ))}
        </ol>
      )}
    </section>
  );
}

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

  const blocked = report.timeline.filter(
    (entry) => entry.type === "CHAT_BLOCKED",
  ).length;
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
      <header className="mb-5">
        <h1 className="text-heading-24 font-bold wrap-anywhere">
          방송 리포트{broadcast && ` · ${broadcast.title}`}
        </h1>
        {broadcast?.startedAt && (
          <p className="mt-1 text-body-14 text-gray-500">
            {koreanTime(broadcast.startedAt)} 시작
          </p>
        )}
      </header>
      <dl className="grid grid-cols-2 gap-px overflow-hidden rounded-lg border border-gray-200 bg-gray-200 md:grid-cols-4">
        {summary.map(({ label, value }) => (
          <div key={label} className="bg-white px-3 py-4 md:px-4">
            <dt className="text-caption-13 text-gray-500">{label}</dt>
            <dd className="mt-1 text-heading-24 font-bold wrap-anywhere break-keep tabular-nums">
              {value}
            </dd>
          </div>
        ))}
      </dl>
      <p className="mt-3 flex flex-wrap justify-between gap-2 text-body-15">
        동시 시청자 최고점
        <strong className="tabular-nums">
          {report.peak
            ? `${report.peak.count.toLocaleString("ko-KR")}명 · ${elapsed(report.peak.offsetMs)}`
            : "기록 없음"}
        </strong>
      </p>
      <Timeline report={report} />
      <h2 className="mt-8 mb-3 text-heading-20 font-bold">추가 지표</h2>
      <dl className="divide-y divide-gray-200 border-y border-gray-200 text-body-14">
        <div className="flex min-h-13 items-center justify-between gap-3">
          <dt>가린 채팅</dt>
          <dd>
            {blocked ? `${blocked.toLocaleString("ko-KR")}건` : "기록 없음"}
          </dd>
        </div>
        {MISSING_METRICS.map((label) => (
          <div
            key={label}
            className="flex min-h-13 items-center justify-between gap-3"
          >
            <dt>{label}</dt>
            <dd className="text-gray-500">기록 없음</dd>
          </div>
        ))}
      </dl>
    </>
  );
}
