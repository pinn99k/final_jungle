import { useQuery } from "@tanstack/react-query";
import { applicantsQuery } from "../api/queries";
import { koreanTime } from "../ui/format";
import { Notice } from "../ui/parts";

/** 기업이 보는 지원자. 먼저 지원한 사람부터 나온다. */
export function Applicants({ id }: { id: number }) {
  const { data, error, refetch } = useQuery(applicantsQuery(id));
  return (
    <>
      <h2 className="mb-3 text-heading-20 font-extrabold">
        지원한 쇼호스트{data && data.length > 0 && ` ${data.length}명`}
      </h2>
      {!data ? (
        <Notice onRetry={error ? refetch : undefined}>
          {error ? error.message : "불러오는 중"}
        </Notice>
      ) : data.length === 0 ? (
        <Notice>아직 지원한 쇼호스트가 없어요.</Notice>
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
