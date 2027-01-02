import { useQuery } from "@tanstack/react-query";
import { productQaQuery } from "../api/queries";
import { FOCUS } from "../ui/parts";

/** 상품 상세와 방송에서 조회 결과를 공유한다. 기능을 꺼 둔 경우에는 자리를 남기지 않는다. */
export function AiManager() {
  const qa = useQuery({ ...productQaQuery, enabled: false });
  if (qa.data !== undefined || !qa.isError) return null;
  return (
    <div className="viewer-ai flex flex-wrap items-center justify-between gap-x-2 px-3 text-body-14 text-gray-500">
      <span role="status">AI 질문을 불러오지 못했어요.</span>
      <button
        type="button"
        aria-label="AI 질문 다시 불러오기"
        disabled={qa.isFetching}
        onClick={() => void qa.refetch()}
        className={`min-h-11 font-bold text-brand-600 ${FOCUS}`}
      >
        다시 시도
      </button>
    </div>
  );
}
