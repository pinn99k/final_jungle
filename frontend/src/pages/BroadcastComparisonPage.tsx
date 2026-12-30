import "./insights.css";
import { useQuery } from "@tanstack/react-query";
import type { HostComparison, ProductComparison } from "../api/broadcasts";
import { broadcastComparisonQuery } from "../api/queries";
import { LoginLink } from "../auth/LoginLink";
import { useMember } from "../auth/member";
import { comma, won } from "../ui/format";
import { LinkButton, Notice, PageTitle } from "../ui/parts";

type Row = HostComparison | ProductComparison;

const note = "block text-caption-12 font-normal text-gray-500";
const mobileLabel = note + " mb-1 md:hidden";

function AverageVisitors({ row }: { row: HostComparison }) {
  if (row.averageVisitors === null) return <>기록 없음</>;
  return (
    <>
      {comma(row.averageVisitors)}명
      {row.recordedCount < row.broadcastCount && (
        <span className={note}>
          {comma(row.broadcastCount)}회 중 {comma(row.recordedCount)}회 기준
        </span>
      )}
    </>
  );
}

function ComparisonTable({
  title,
  nameLabel,
  metricLabel,
  rows,
}: {
  title: string;
  nameLabel: string;
  metricLabel: string;
  rows: Row[];
}) {
  const high = rows.reduce((max, row) => Math.max(max, row.averageSales), 0);
  const names = new Set<string>();
  const duplicates = new Set<string>();
  for (const row of rows) {
    if (names.has(row.name)) duplicates.add(row.name);
    names.add(row.name);
  }

  return (
    <section className="comparison-section">
      <h2 className="mb-4 text-heading-20 font-extrabold md:text-heading-24">
        {title}
      </h2>
      {rows.length === 0 ? (
        <p className="text-body-14 text-gray-500">비교할 상품이 없어요.</p>
      ) : (
        <table
          aria-label={title}
          className="results-table w-full table-fixed text-right text-body-14 break-keep wrap-anywhere tabular-nums max-md:block"
        >
          <thead className="bg-gray-50 max-md:sr-only">
            <tr className="h-13">
              <th scope="col" className="w-[28%] pl-3 text-left">
                {nameLabel}
              </th>
              <th scope="col">방송 수</th>
              <th scope="col">{metricLabel}</th>
              <th scope="col" className="w-[14%]">
                회당 주문
              </th>
              <th scope="col" className="w-[24%] pr-3">
                회당 판매 금액
              </th>
            </tr>
          </thead>
          <tbody className="divide-y divide-gray-200 border-b border-gray-200 max-md:block max-md:border-t">
            {rows.map((row) => {
              const host = "averageVisitors" in row;
              return (
                <tr
                  key={host ? row.name : row.productId}
                  className="max-md:grid max-md:grid-cols-[1fr_0.8fr_1.2fr] max-md:gap-x-2 max-md:gap-y-3 max-md:py-4 md:h-13"
                >
                  <th
                    scope="row"
                    className="col-span-2 text-left font-bold md:px-3 md:py-1"
                  >
                    {row.name}
                    {host && row.selfHosted && (
                      <span className={note}>기업 직접 진행</span>
                    )}
                    {!host && duplicates.has(row.name) && (
                      <span className={note}>상품 번호 {row.productId}</span>
                    )}
                  </th>
                  <td>
                    <span className="md:hidden" aria-hidden="true">
                      방송{" "}
                    </span>
                    {comma(row.broadcastCount)}회
                    {row.broadcastCount < 3 && (
                      <span className={note}>방송 수가 적어요</span>
                    )}
                  </td>
                  <td>
                    <span aria-hidden="true" className={mobileLabel}>
                      {metricLabel}
                    </span>
                    {host ? (
                      <AverageVisitors row={row} />
                    ) : (
                      comma(row.averageQuantity) + "개"
                    )}
                  </td>
                  <td>
                    <span aria-hidden="true" className={mobileLabel}>
                      회당 주문
                    </span>
                    {comma(row.averageOrders)}건
                  </td>
                  <td className="average-sales md:pr-3">
                    <span aria-hidden="true" className={mobileLabel}>
                      회당 판매 금액
                    </span>
                    {high > 0 && (
                      <span aria-hidden className="sales-track">
                        <span
                          style={{
                            width: (row.averageSales / high) * 100 + "%",
                          }}
                        />
                      </span>
                    )}
                    {won(row.averageSales)
                      .split(/(?<=,)/)
                      .map((part, index) => (
                        <span key={index} className="inline-block">
                          {part}
                        </span>
                      ))}
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      )}
    </section>
  );
}

export function BroadcastComparisonPage() {
  const member = useMember();
  const company = member?.role === "COMPANY";
  const canCompare = company || member?.role === "SHOWHOST";
  const { data, error, isFetchedAfterMount, refetch } = useQuery({
    ...broadcastComparisonQuery,
    enabled: canCompare,
  });
  if (member === undefined) return <Notice>불러오는 중</Notice>;
  if (!member || error?.code === "UNAUTHORIZED") {
    return (
      <Notice action={<LoginLink />}>
        로그인해야 방송 성과를 비교할 수 있어요.
      </Notice>
    );
  }
  if (!canCompare || error?.code === "FORBIDDEN") {
    return <Notice>방송 성과를 비교할 권한이 없어요.</Notice>;
  }
  if (error)
    return <Notice onRetry={refetch}>방송 성과를 불러오지 못했어요.</Notice>;
  if (!isFetchedAfterMount || !data) return <Notice>불러오는 중</Notice>;

  const empty = company ? data.hosts.length === 0 : data.products.length === 0;
  return (
    <div className="desk-page comparison-page">
      <PageTitle action={<LinkButton to="/studio">내 방송으로</LinkButton>}>
        방송 성과 비교
      </PageTitle>
      {empty ? (
        <Notice>
          {company
            ? "아직 비교할 종료 방송이 없어요."
            : "종료한 방송에 직접 소개한 상품 기록이 없어요."}
        </Notice>
      ) : (
        <>
          <p className="mb-10 text-body-15 break-keep text-gray-500">
            {company
              ? "전체 기간의 종료 방송을 비교해요."
              : "전체 기간의 종료 방송 중 직접 소개한 기록이 있는 상품만 비교해요."}{" "}
            주문이 없던 방송도 평균에 포함해요.
          </p>
          <div className="grid min-w-0 grid-cols-1 gap-10 md:gap-14">
            {company && (
              <ComparisonTable
                title="진행자별 성과"
                nameLabel="진행자"
                metricLabel="회당 누적 시청자"
                rows={data.hosts}
              />
            )}
            <ComparisonTable
              title="상품별 성과"
              nameLabel="상품명"
              metricLabel="회당 판매 수량"
              rows={data.products}
            />
          </div>
          {data.products.length > 0 && (
            <p className="mt-3 text-caption-13 break-keep text-gray-500">
              {company
                ? "상품을 등록했다면 소개하지 않은 방송도 상품별 평균에 포함해요."
                : "한 방송에서 여러 번 소개해도 1회로 세고, 그 방송의 해당 상품 주문을 모두 합산해요."}
            </p>
          )}
        </>
      )}
    </div>
  );
}
