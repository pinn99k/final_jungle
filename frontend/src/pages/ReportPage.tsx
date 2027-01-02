import "./insights.css";
import { useState } from "react";
import { useMember } from "../auth/member";
import { ViewerTrend } from "./ViewerTrend";
import { useQuery } from "@tanstack/react-query";
import type {
  BroadcastReport,
  EndReason,
  ReportReaction,
} from "../api/broadcasts";
import { broadcastQuery, broadcastReportQuery } from "../api/queries";
import { LoginLink } from "../auth/LoginLink";
import { comma, elapsed, koreanTime, won } from "../ui/format";
import { ReviewSection } from "../reviews/ReviewSection";
import { StatusBadge } from "../ui/Badges";
import { Button, LinkButton, Missing, Notice, PageTitle } from "../ui/parts";

const END_REASON: Record<EndReason, string> = {
  HOST: "쇼호스트 종료",
  OPERATOR: "운영자 종료",
  TIME_LIMIT: "최대 방송 시간 초과",
};

const heading = "text-heading-20 font-bold md:text-heading-24";
const events = {
  STARTED: "방송 시작",
  ENTERED: "시청자 입장",
  PURCHASED: "구매",
  PRODUCT_CHANGED: "상품 소개",
  CHAT_BLOCKED: "가린 채팅",
  ENDED: "방송 종료",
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
      className="report-events flex min-h-0 flex-col"
      aria-labelledby="timeline-heading"
    >
      <h2 id="timeline-heading" className={heading + " mb-4"}>
        시간순 기록
      </h2>
      {report.timeline.length === 0 ? (
        <p className="text-body-14 text-gray-500">기록 없음</p>
      ) : (
        <div className="overflow-y-auto px-1">
          <ol className="divide-y divide-gray-200">
            {entries.map((entry, index) => {
              const name = events[entry.type];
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
                  data-event={entry.type}
                  className="grid grid-cols-[3.5rem_minmax(0,1fr)] items-baseline gap-3 py-4 text-body-14 first:pt-0"
                >
                  <span className="text-caption-13 text-gray-500 tabular-nums">
                    {elapsed(entry.offsetMs)}
                  </span>
                  <div className="flex flex-wrap items-baseline gap-x-2 gap-y-1 break-keep wrap-anywhere">
                    <strong
                      className={
                        entry.type === "CHAT_BLOCKED"
                          ? "text-danger"
                          : undefined
                      }
                    >
                      {title}
                    </strong>
                    {detail && (
                      <span className="text-caption-13 text-gray-500 tabular-nums">
                        {detail}
                      </span>
                    )}
                  </div>
                </li>
              );
            })}
          </ol>
          {limit < report.timeline.length && (
            <Button
              tone="plain"
              className="my-1 w-full"
              onClick={() => setLimit(limit + 100)}
            >
              기록 더 보기
            </Button>
          )}
        </div>
      )}
    </section>
  );
}

function people(count: number | null) {
  return count == null ? "기록 없음" : comma(count) + "명";
}

function reactionMetric(name: string, reaction: ReportReaction | null) {
  return reaction
    ? [
        name,
        people(reaction.visitorCount),
        "총 " + comma(reaction.totalCount) + "회",
      ]
    : [name, "기록 없음"];
}

const productLabel = "block text-caption-12 text-gray-500 @min-[40rem]:hidden";

function Products({ products }: { products: BroadcastReport["products"] }) {
  return (
    <section className="@container min-w-0">
      <h2 className={heading}>상품별 성과</h2>
      {products.length === 0 ? (
        <p className="mt-4 text-body-14 text-gray-500">상품 기록 없음</p>
      ) : (
        <>
          <table
            aria-label="상품별 성과"
            className="results-table mt-4 w-full table-fixed text-right text-body-14 tabular-nums @max-[40rem]:block"
          >
            <thead className="bg-gray-50 @max-[40rem]:sr-only">
              <tr className="h-13">
                <th scope="col" className="w-[19%] pl-2 text-left">
                  상품명
                </th>
                <th scope="col">소개 시간</th>
                <th scope="col">신규 입장</th>
                <th scope="col">누른 사람</th>
                <th scope="col" className="w-[12%]">
                  다시 본 사람
                </th>
                <th scope="col">구매자</th>
                <th scope="col">주문</th>
                <th scope="col" className="w-[19%] pr-2">
                  판매 금액
                </th>
              </tr>
            </thead>
            <tbody className="@max-[40rem]:block">
              {products.map((p, i) => (
                <tr
                  key={i}
                  className="border-b border-gray-200 break-keep wrap-anywhere @max-[40rem]:grid @max-[40rem]:grid-cols-4 @max-[40rem]:gap-x-2 @max-[40rem]:gap-y-3 @max-[40rem]:py-4 @min-[40rem]:h-13"
                >
                  <th
                    scope="row"
                    className="col-span-full text-left font-medium @min-[40rem]:p-2"
                  >
                    {p.name}
                  </th>
                  <td>
                    <span aria-hidden="true" className={productLabel}>
                      소개 시간
                    </span>
                    {p.introducedMs === null
                      ? "기록 없음"
                      : elapsed(p.introducedMs)}
                  </td>
                  <td>
                    <span aria-hidden="true" className={productLabel}>
                      신규 입장
                    </span>
                    {people(p.newVisitorCount)}
                  </td>
                  <td>
                    <span aria-hidden="true" className={productLabel}>
                      누른 사람
                    </span>
                    {people(p.clickerCount)}
                  </td>
                  <td>
                    <span aria-hidden="true" className={productLabel}>
                      다시 본 사람
                    </span>
                    {people(p.sceneViewerCount)}
                  </td>
                  <td>
                    <span aria-hidden="true" className={productLabel}>
                      구매자
                    </span>
                    {people(p.buyerCount)}
                  </td>
                  <td>
                    <span aria-hidden="true" className={productLabel}>
                      주문
                    </span>
                    {comma(p.orderCount)}건
                  </td>
                  <td className="@max-[40rem]:col-span-2 @min-[40rem]:pr-2">
                    <span aria-hidden="true" className={productLabel}>
                      판매 금액
                    </span>
                    <SalesAmount amount={p.salesAmount} />
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <div className="mt-3 grid gap-1 text-caption-12 break-keep text-gray-500">
            <p>신규 입장은 소개 중 방송에 처음 들어온 브라우저 수예요.</p>
            <p>
              상품 누름과 지난 장면 보기는 상품별로 브라우저당 한 명으로 세요.
            </p>
            <p>같은 계정이 같은 상품을 여러 번 사도 구매자는 한 명이에요.</p>
            <p>묶음 주문은 상품별로 1건씩, 전체는 1건으로 세요.</p>
          </div>
        </>
      )}
    </section>
  );
}

function SalesAmount({ amount }: { amount: number }) {
  const value = won(amount);
  // 긴 금액은 쉼표 뒤에서만 줄을 바꿔 마지막 세 자리와 '원'을 함께 둔다.
  return (
    <span className="text-balance">
      {value.split(/(?<=,)/).map((group, index) => (
        <span key={index} className="inline-block">
          {group}
        </span>
      ))}
    </span>
  );
}

function BriefingDetails({
  products,
}: {
  products: BroadcastReport["products"];
}) {
  let first: BroadcastReport["products"][number] | undefined;
  let count = 0;
  for (const product of products) {
    if (product.orderCount === 0) continue;
    if (!first || product.salesAmount > first.salesAmount) {
      first = product;
      count = 1;
    } else if (product.salesAmount === first.salesAmount) {
      count++;
    }
  }

  return (
    <dl className="grid gap-x-6 gap-y-3 text-body-14 break-keep wrap-anywhere md:grid-cols-[minmax(0,2fr)_repeat(3,minmax(0,1fr))]">
      <div className="border-b border-gray-200 pb-4 md:border-0 md:pb-0">
        <dt className="font-semibold">
          {!first
            ? "판매 상품"
            : count > 1
              ? `판매액 공동 1위 · ${comma(count)}개 상품`
              : "판매액 1위"}
        </dt>
        {first ? (
          <dd className="mt-1 flex flex-wrap items-baseline gap-x-3 gap-y-1">
            <strong className="text-title-16 text-balance">
              {first.name}
              {count > 1 && " 등"}
            </strong>
            <span className="tabular-nums">
              {count > 1 && "각 "}
              <SalesAmount amount={first.salesAmount} />
            </span>
          </dd>
        ) : (
          <dd className="mt-1 text-gray-500">
            {products.length ? "판매된 상품 없음" : "상품 기록 없음"}
          </dd>
        )}
      </div>
      {["많이 묻는 질문", "미답변 질문", "반응이 좋았던 말"].map((label) => (
        <div
          key={label}
          className="flex justify-between gap-x-4 gap-y-1 md:flex-col md:justify-start"
        >
          <dt className="font-semibold">{label}</dt>
          <dd className="text-gray-500">기록 없음</dd>
        </div>
      ))}
    </dl>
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
      <SalesAmount key="sales" amount={report.salesAmount} />,
      null,
    ],
  ] as const;
  const metrics = [
    reactionMetric("상품 누름", report.productClicks),
    reactionMetric("장면 보기", report.sceneViews),
    ["총 채팅 수", comma(report.chatCount) + "건"],
    ["가린 채팅", blocked ? comma(blocked) + "건" : "기록 없음"],
    [
      "평균 시청 시간",
      report.averageWatchMs === null
        ? "기록 없음"
        : elapsed(report.averageWatchMs),
    ],
    ["AI 답변", "기록 없음"],
    ["위험 발언", "기록 없음"],
  ];
  return (
    <article className="desk-page report-page">
      <header className="mb-6">
        <PageTitle
          action={
            <LinkButton
              to={member?.role === "ADMIN" ? "/admin?view=ended" : "/studio"}
            >
              {member?.role === "ADMIN" ? "끝난 방송으로" : "목록으로"}
            </LinkButton>
          }
        >
          방송 분석 리포트
        </PageTitle>
        <div className="grid grid-cols-[max-content_minmax(0,1fr)] items-start gap-2">
          <StatusBadge status="ENDED" />
          {broadcast && (
            <p className="text-title-16 font-bold break-keep wrap-anywhere">
              {broadcast.title}
            </p>
          )}
        </div>
        <p className="mt-2 flex flex-wrap gap-x-4 gap-y-1 text-caption-13 text-gray-500 tabular-nums">
          {broadcast?.startedAt && (
            <span>{koreanTime(broadcast.startedAt)} 시작</span>
          )}
          <span>방송 시간 {elapsed(report.durationMs)}</span>
          <span>{END_REASON[report.endReason]}</span>
        </p>
      </header>
      <section aria-labelledby="briefing-heading" className="mb-10 md:mb-12">
        <h2 id="briefing-heading" className={heading}>
          방송 종료 브리핑
        </h2>
        <dl className="report-summary">
          {summary.map(([label, value, note]) => (
            <div key={label} className="min-w-0">
              <dt className="text-caption-13 text-gray-500">{label}</dt>
              <dd className="mt-1 text-heading-24 font-bold wrap-anywhere tabular-nums">
                {value}
              </dd>
              {note && (
                <dd className="mt-1 text-caption-12 text-gray-500">{note}</dd>
              )}
            </div>
          ))}
        </dl>
        <BriefingDetails products={report.products} />
      </section>

      <div className="report-layout">
        <div className="grid min-w-0 content-start gap-10 md:gap-14">
          <section className="min-w-0">
            <ViewerTrend key={id} id={id} report={report} />
          </section>
          <Products products={report.products} />
          <section className="min-w-0">
            <h2 className={heading}>시청자 반응</h2>
            <dl className="report-metrics">
              {metrics.map(([label, value, note]) => (
                <div key={label} className="min-w-0">
                  <dt className="text-caption-13 text-gray-500">{label}</dt>
                  <dd
                    className={
                      value === "기록 없음"
                        ? "mt-1 text-body-14 text-gray-500"
                        : "mt-1 text-heading-24 font-bold wrap-anywhere tabular-nums"
                    }
                  >
                    {value}
                  </dd>
                  {note && (
                    <dd className="mt-1 text-caption-12 text-gray-500 tabular-nums">
                      {note}
                    </dd>
                  )}
                </div>
              ))}
            </dl>
            <p className="mt-3 text-caption-12 break-keep text-gray-500">
              같은 브라우저에서 여러 상품을 눌러도 누른 사람은 한 명이에요. 장면
              보기도 같은 기준이에요. 방송 종료 후 5분까지 받은 반응은 리포트를
              다시 열면 반영돼요.
            </p>
          </section>
        </div>
        <div className="report-sidebar">
          {(member?.role === "COMPANY" || member?.role === "SHOWHOST") && (
            <ReviewSection key={`review-${id}`} id={id} role={member.role} />
          )}
          <Timeline report={report} />
        </div>
      </div>
    </article>
  );
}
