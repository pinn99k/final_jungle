import type { Chapter, TimelineHistory } from "../api/chapters";
import { elapsed } from "../ui/format";
import { NextIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import type { Introduce } from "./useIntroduce";

type Props = {
  data?: TimelineHistory;
  products: Introduce;
  recording: boolean;
  ready: boolean;
  error: boolean;
  retry: () => void;
  edit: (mark: Chapter) => void;
};

/** 발화 기준의 목차와 실제 구매 대상이 바뀐 이력을 구분한다. */
export function ChapterHistory({
  data,
  products,
  recording,
  ready,
  error,
  retry,
  edit,
}: Props) {
  const entries = data?.marks;
  return (
    <section aria-label="기록한 목차">
      {error ? (
        <p
          role="alert"
          className="flex items-center justify-between gap-2 py-2 text-body-14 text-warning"
        >
          {entries
            ? "이전 목차를 보여 드리고 있어요."
            : "목차를 불러오지 못했어요."}
          <button
            className={`min-h-11 shrink-0 px-1 font-bold underline ${FOCUS}`}
            onClick={retry}
          >
            다시 불러오기
          </button>
        </p>
      ) : (
        !entries && (
          <p role="status" className="py-5 text-body-14 text-gray-500">
            목차를 불러오고 있어요.
          </p>
        )
      )}
      {!!data?.introductions.length && (
        <details className="group/period border-b border-gray-200 text-body-14">
          <summary
            className={`flex min-h-12 cursor-pointer list-none items-center gap-2 font-bold [&::-webkit-details-marker]:hidden ${FOCUS}`}
          >
            상품 소개 이력{" "}
            <span className="tabular-nums">{data.introductions.length}</span>
            <NextIcon className="ml-auto size-4 rotate-90 group-open/period:-rotate-90" />
          </summary>
          <p className="mb-1 text-caption-13 break-keep text-gray-500">
            시청자 화면에 소개 상품으로 표시한 시간이에요. 목차를 수정해도
            바뀌지 않아요.
          </p>
          <ol className="mb-2 divide-y divide-gray-200">
            {data.introductions.map((period) => (
              <li
                className="flex items-center justify-between gap-3 py-2"
                key={period.eventId}
              >
                <b className="wrap-anywhere">
                  {
                    products.products.find((p) => p.id === period.productId)
                      ?.name
                  }
                </b>
                <span className="shrink-0 tabular-nums">
                  {elapsed(period.offsetMs)} –{" "}
                  {period.endedMs === null
                    ? "소개 중"
                    : elapsed(period.endedMs)}
                </span>
              </li>
            ))}
          </ol>
        </details>
      )}
      {entries &&
        (entries.length ? (
          <ol className="divide-y divide-gray-200">
            {entries.map((mark) => {
              const item = products.products.find(
                (p) => p.id === mark.productId,
              );
              return (
                <li
                  key={JSON.stringify(mark)}
                  className="flex items-center gap-3 py-3"
                >
                  <span className="text-caption-13 font-bold text-brand-600 tabular-nums">
                    {elapsed(mark.offsetMs)}
                  </span>
                  <div className="min-w-0 flex-1">
                    <p className="text-body-15 font-bold">{mark.topic}</p>
                    <p className="mt-0.5 text-caption-13 text-gray-500 wrap-anywhere">
                      {mark.manual ? "직접" : "AI"} · {item?.name}
                    </p>
                  </div>
                  <button
                    className={`min-h-11 min-w-11 rounded-lg text-body-14 font-bold hover:bg-gray-100 ${FOCUS}`}
                    disabled={!ready || !item}
                    aria-label={`${elapsed(mark.offsetMs)} ${mark.topic} 수정`}
                    onClick={() => edit(mark)}
                  >
                    수정
                  </button>
                </li>
              );
            })}
          </ol>
        ) : (
          <p className="py-6 text-body-14 break-keep text-gray-500">
            {!recording
              ? "기록된 목차가 없어요. AI 타임라인을 켜면 그때부터 기록해요."
              : products.introducing
                ? "AI가 설명을 듣고 주제를 기록해요. 직접 추가할 수도 있어요."
                : "상품을 선택하면 이곳에 목차가 쌓여요."}
          </p>
        ))}
    </section>
  );
}
