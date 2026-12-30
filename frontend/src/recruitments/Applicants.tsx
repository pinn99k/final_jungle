import { useQuery } from "@tanstack/react-query";
import { aiAvailabilityQuery, applicantsQuery } from "../api/queries";
import { koreanTime } from "../ui/format";
import { withProducts } from "../studio/picked";
import { LinkButton, Notice } from "../ui/parts";

/** 기업이 보는 지원자. 먼저 지원한 사람부터 나온다. */
export function Applicants({
  id,
  productIds,
}: {
  id: number;
  /** AI에게 맡길 때 그대로 담아 갈 상품. */
  productIds: number[];
}) {
  const { data, error, refetch } = useQuery(applicantsQuery(id));
  const { data: ai, isPending } = useQuery(aiAvailabilityQuery);
  return (
    <>
      <h2 className="mb-3 text-heading-20 font-extrabold">
        지원한 쇼호스트{data && data.length > 0 && ` ${data.length}명`}
      </h2>
      {!data || (data.length === 0 && isPending) ? (
        <Notice onRetry={error ? refetch : undefined}>
          {error ? error.message : "불러오는 중"}
        </Notice>
      ) : data.length === 0 ? (
        <Notice
          action={
            ai?.open && (
              <LinkButton to={withProducts("/studio/ai/new", productIds)}>
                AI에게 맡기기
              </LinkButton>
            )
          }
        >
          아직 지원한 쇼호스트가 없어요.
          {ai?.open && " 기다리지 않고 AI에게 방송을 맡길 수도 있어요."}
        </Notice>
      ) : (
        <ol className="mb-5 divide-y divide-gray-200 border-y border-gray-200">
          {data.map(({ showhostId, nickname, message, appliedAt }) => (
            <li key={showhostId} className="py-4">
              <p className="flex flex-wrap items-baseline justify-between gap-x-3">
                <b className="text-title-16 wrap-anywhere">{nickname}</b>
                <span className="text-caption-13 text-gray-500 tabular-nums">
                  {koreanTime(appliedAt)}
                </span>
              </p>
              {message && (
                <p className="mt-2 text-body-15 leading-relaxed break-keep wrap-anywhere whitespace-pre-line">
                  {message}
                </p>
              )}
            </li>
          ))}
        </ol>
      )}
    </>
  );
}
