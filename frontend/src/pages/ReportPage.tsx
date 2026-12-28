import { useState } from "react";
import { useMember } from "../auth/member";
import { ViewerTrend } from "./ViewerTrend";
import { useQuery } from "@tanstack/react-query";
import type { BroadcastReport, EndReason } from "../api/broadcasts";
import { broadcastQuery, broadcastReportQuery } from "../api/queries";
import { LoginLink } from "../auth/LoginLink";
import { comma, elapsed, koreanTime, won } from "../ui/format";
import { LinkButton, Missing, Notice } from "../ui/parts";

const END_REASON: Record<EndReason, string> = {
  HOST: "쇼호스트 종료",
  OPERATOR: "운영자 종료",
  PROFANITY: "위험 발언으로 종료",
  TIME_LIMIT: "최대 방송 시간 초과",
};

const MISSING_METRICS = ["상품 누름", "장면 보기", "AI 답변", "위험 발언"];

const panel = "rounded-xl border border-gray-200 bg-white p-4 shadow-xs sm:p-5";
const heading = "text-title-16 font-bold";
const events = {
  STARTED: ["방송 시작", "M7 4 L20 12 L7 20 Z"],
  ENTERED: [
    "시청자 입장",
    "M8 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0M4 21a8 6 0 0 1 16 0",
  ],
  PURCHASED: ["구매", "M4 8H20L21 21H3ZM9 10V6a3 3 0 0 1 6 0V10"],
  PRODUCT_CHANGED: ["상품 소개", "M3 4H13L22 13L13 22L3 12ZM8 8h1v1H8Z"],
  CHAT_BLOCKED: ["가린 채팅", "M5 5H21V17H9L4 21V5ZM3 2L22 21"],
  ENDED: ["방송 종료", "M5 5H19V19H5Z"],
};
function Timeline({ report }: { report: BroadcastReport }) {
  const [limit, setLimit] = useState(100);
  const entries = report.timeline.slice(0, limit);
  const totals: number[] = [];
  for (const entry of entries) {
    totals.push((totals.at(-1) ?? 0) + (entry.type === "ENTERED" ? 1 : 0));
  }
  return (
    <section
      className={panel + " flex min-h-0 flex-col lg:absolute lg:inset-0"}
      aria-labelledby="timeline-heading"
    >
      <h2 id="timeline-heading" className={heading + " mb-3"}>
        시간순 기록
      </h2>
      {report.timeline.length === 0 ? (
        <p className="text-body-14 text-gray-500">기록 없음</p>
      ) : (
        <div className="overflow-y-auto lg:pr-1">
          <ol>
            {entries.map((entry, index) => {
              const [name, path] = events[entry.type];
              const title =
                entry.type === "PRODUCT_CHANGED" && !entry.productName
                  ? "상품 설명 종료"
                  : name;
              const detail =
                entry.type === "ENTERED"
                  ? "누적 " + comma(totals[index]) + "명"
                  : entry.type === "PRODUCT_CHANGED"
                    ? entry.productName
                    : entry.type === "PURCHASED"
                      ? [entry.productName, won(entry.amount)]
                          .filter(Boolean)
                          .join(" · ")
                      : entry.type === "CHAT_BLOCKED"
                        ? "욕설 채팅 차단"
                        : entry.type === "ENDED"
                          ? END_REASON[report.endReason]
                          : null;
              return (
                <li
                  key={index}
                  className="group grid grid-cols-[3.5rem_1.75rem_1fr] gap-2 pb-5 text-body-14 last:pb-0"
                >
                  <span className="mt-1 text-caption-13 font-medium tabular-nums">
                    {elapsed(entry.offsetMs)}
                  </span>
                  <div className="relative flex justify-center before:absolute before:top-7 before:-bottom-5 before:border-l before:border-gray-200 group-last:before:hidden">
                    <span
                      className={`grid size-7 place-items-center rounded-full ${entry.type === "PURCHASED" ? "bg-report/10 text-report" : entry.type === "CHAT_BLOCKED" ? "bg-danger-soft text-danger" : "bg-gray-100"}`}
                    >
                      <svg
                        aria-hidden="true"
                        viewBox="0 0 24 24"
                        className="size-4"
                        stroke="currentColor"
                        fill="none"
                        strokeWidth="1.7"
                        strokeLinejoin="round"
                      >
                        <path d={path} />
                      </svg>
                    </span>
                  </div>
                  <div className="mt-1 wrap-anywhere">
                    <strong>{title}</strong>
                    {detail && (
                      <p className="mt-1 text-caption-13 text-gray-500">
                        {detail}
                      </p>
                    )}
                  </div>
                </li>
              );
            })}
          </ol>
          {limit < report.timeline.length && (
            <button
              type="button"
              className="mt-4 min-h-11 w-full rounded-lg border border-gray-200 text-body-14 hover:bg-gray-50"
              onClick={() => setLimit(limit + 100)}
            >
              기록 더 보기
            </button>
          )}
        </div>
      )}
    </section>
  );
}

function Products({ products }: { products: BroadcastReport["products"] }) {
  return (
    <section className={panel}>
      <h2 className={heading}>상품별 성과</h2>
      {products.length === 0 ? (
        <p className="mt-4 text-body-14 text-gray-500">상품 기록 없음</p>
      ) : (
        <>
          <table className="mt-3 w-full table-fixed text-right text-caption-12 tabular-nums sm:text-body-14">
            <thead className="bg-gray-50">
              <tr className="h-11">
                <th scope="col" className="w-[34%] pl-2 text-left sm:w-[42%]">
                  상품명
                </th>
                <th scope="col">소개 시간</th>
                <th scope="col" className="w-[16%]">
                  구매
                </th>
                <th scope="col" className="w-[28%] pr-2 sm:w-[22%]">
                  판매 금액
                </th>
              </tr>
            </thead>
            <tbody>
              {products.map((p, i) => (
                <tr
                  key={i}
                  className="h-13 border-b border-gray-200 wrap-anywhere"
                >
                  <th scope="row" className="px-2 py-2 text-left font-medium">
                    {p.name}
                  </th>
                  <td>
                    {p.introducedMs === null
                      ? "기록 없음"
                      : elapsed(p.introducedMs)}
                  </td>
                  <td>{comma(p.orderCount)}건</td>
                  <td className="pr-2">{won(p.salesAmount)}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="mt-3 text-caption-12 text-gray-500">
            묶음 주문은 상품별로 1건씩, 전체는 1건으로 세요.
          </p>
        </>
      )}
    </section>
  );
}

function TotalSales({ amount }: { amount: number }) {
  const value = won(amount);
  if (amount < 100_000) return value;

  // 긴 금액은 쉼표 뒤에서만 줄을 바꿔 마지막 세 자리와 '원'을 함께 둔다.
  return (
    <span className="block text-title-16 text-balance @min-[8rem]:text-heading-20 @min-[10rem]:text-heading-24">
      {value.split(/(?<=,)/).map((group, index) => (
        <span key={index} className="inline-block">
          {group}
        </span>
      ))}
    </span>
  );
}

export function ReportPage({ id }: { id: number }) {
  const member = useMember();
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
    [
      "누적 시청자 수",
      report.visitorCount === null
        ? "기록 없음"
        : comma(report.visitorCount) + "명",
      "중복 입장 제외",
    ],
    [
      "최고 동시 시청자",
      report.peak ? comma(report.peak.count) + "명" : "기록 없음",
      report.peak ? "첫 최고점 " + elapsed(report.peak.offsetMs) : null,
    ],
    ["총 구매 건수", comma(report.orderCount) + "건", "주문 기준"],
    [
      "총 판매 금액",
      <TotalSales key="sales" amount={report.salesAmount} />,
      null,
    ],
    [
      "가린 채팅",
      blocked ? comma(blocked) + "건" : "기록 없음",
      "욕설 자동 차단",
    ],
  ] as const;
  const metrics = [
    ["총 채팅 수", comma(report.chatCount) + "건"],
    [
      "평균 시청 시간",
      report.averageWatchMs === null
        ? "기록 없음"
        : elapsed(report.averageWatchMs),
    ],
    ...MISSING_METRICS.map((name) => [name, "기록 없음"]),
  ];
  return (
    <>
      <header className="mb-5 flex flex-wrap items-center justify-between gap-3">
        <div className="min-w-0">
          <div className="flex flex-wrap items-center gap-2">
            <h1 className="text-heading-24 font-bold wrap-anywhere">
              방송 분석 리포트{broadcast && " — " + broadcast.title}
            </h1>
            <span className="rounded-full bg-gray-900 px-2 py-1 text-caption-12 font-semibold text-white">
              방송 종료
            </span>
          </div>
          <p className="mt-2 flex flex-wrap gap-x-4 gap-y-1 text-caption-13 text-gray-500">
            {broadcast?.startedAt && (
              <span>{koreanTime(broadcast.startedAt)} 시작</span>
            )}
            <span>방송 시간 {elapsed(report.durationMs)}</span>
            <span>{END_REASON[report.endReason]}</span>
          </p>
        </div>
        <LinkButton
          to={member?.role === "ADMIN" ? "/admin" : "/studio"}
          className="rounded-lg text-body-14"
        >
          {member?.role === "ADMIN" ? "운영으로" : "목록으로"}
        </LinkButton>
      </header>
      <dl className="mb-4 grid grid-cols-2 gap-3 lg:grid-cols-5">
        {summary.map(([label, value, note]) => (
          <div
            key={label}
            className="rounded-xl border border-gray-200 bg-white p-4 shadow-xs last:col-span-2 lg:last:col-span-1"
          >
            <dt className="text-caption-13 font-semibold text-gray-500">
              {label}
            </dt>
            <dd className="@container mt-1 text-heading-24 font-bold wrap-anywhere tabular-nums">
              {value}
            </dd>
            {note && (
              <dd className="mt-1 text-caption-12 text-gray-500">{note}</dd>
            )}
          </div>
        ))}
      </dl>
      <div className="grid gap-4 lg:grid-cols-[minmax(0,2fr)_minmax(20rem,1fr)]">
        <div className="grid min-w-0 gap-4">
          <section className={panel}>
            <h2 className={heading}>동시 시청자 수 추이</h2>
            <ViewerTrend report={report} />
          </section>
          <Products products={report.products} />
          <section className={panel}>
            <h2 className={heading}>시청자 반응 및 추가 지표</h2>
            <dl className="mt-4 grid grid-cols-2 gap-y-4 sm:grid-cols-3">
              {metrics.map(([label, value]) => (
                <div key={label} className="border-l-2 border-gray-200 pl-3">
                  <dt className="text-caption-13 text-gray-500">{label}</dt>
                  <dd
                    className={
                      value === "기록 없음"
                        ? "mt-1 text-body-14 text-gray-500"
                        : "mt-1 text-title-16 font-bold tabular-nums"
                    }
                  >
                    {value}
                  </dd>
                </div>
              ))}
            </dl>
          </section>
        </div>
        <div className="relative min-w-0">
          <Timeline report={report} />
        </div>
      </div>
    </>
  );
}
