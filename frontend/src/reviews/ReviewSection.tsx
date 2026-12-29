import { useQuery } from "@tanstack/react-query";
import { reviewQuery } from "../api/queries";
import { koreanTime } from "../ui/format";
import { StarFilledIcon } from "../ui/icons";
import { Notice } from "../ui/parts";
import { ReviewForm } from "./ReviewForm";

/** 리포트에서 맡긴 기업이 평가를 남기고, 진행한 쇼호스트가 그것을 본다. */
export function ReviewSection({
  id,
  role,
}: {
  id: number;
  role: "COMPANY" | "SHOWHOST";
}) {
  const { data, error, refetch } = useQuery(reviewQuery(id));
  // 기업이 직접 진행한 방송에는 평가할 사람이 없다.
  if (data && role === "COMPANY" && !data.canReview && !data.review) {
    return null;
  }
  return (
    <section className="mb-10 max-w-160 md:mb-14">
      <h2 className="mb-2 text-heading-20 font-bold md:text-heading-24">
        {role === "COMPANY" ? "쇼호스트 평가" : "기업이 남긴 평가"}
      </h2>
      {!data ? (
        <Notice onRetry={error ? refetch : undefined}>
          {error ? error.message : "불러오는 중"}
        </Notice>
      ) : data.review ? (
        <Review {...data.review} />
      ) : data.canReview ? (
        <ReviewForm id={id} />
      ) : (
        <p className="text-body-15 text-gray-500">아직 남긴 평가가 없어요.</p>
      )}
    </section>
  );
}

function Review({
  stars,
  message,
  reviewedAt,
}: {
  stars: number;
  message: string | null;
  reviewedAt: string;
}) {
  return (
    <div className="border-y border-gray-200 py-4">
      <p className="flex flex-wrap items-center gap-x-3 gap-y-1">
        <span className="flex" aria-hidden>
          {[1, 2, 3, 4, 5].map((each) => (
            <StarFilledIcon
              key={each}
              className={`size-5 ${each <= stars ? "text-brand-600" : "text-gray-300"}`}
            />
          ))}
        </span>
        <b className="text-title-16 tabular-nums">{stars}점</b>
        <span className="text-caption-13 text-gray-500 tabular-nums">
          {koreanTime(reviewedAt)}
        </span>
      </p>
      {message && (
        <p className="mt-2 text-body-15 break-keep wrap-anywhere whitespace-pre-line">
          {message}
        </p>
      )}
    </div>
  );
}
