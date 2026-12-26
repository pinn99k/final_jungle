import { useCallback } from "react";
import { fetchBroadcast } from "../api/broadcasts";
import { Notice, PageTitle, Todo } from "../ui/parts";
import { useLoad } from "../ui/useLoad";

export function ReportPage({ id }: { id: number }) {
  const load = useCallback(() => fetchBroadcast(id), [id]);
  const { data: broadcast, error, reload } = useLoad(load);

  if (error) return <Notice onRetry={reload}>{error.message}</Notice>;
  if (!broadcast) return <Notice>불러오는 중</Notice>;
  return (
    <>
      <PageTitle>방송 리포트: {broadcast.title}</PageTitle>
      <Todo flow="플로우 6. 방송 리포트 보기">
        들어온 사람, 구매, 판매 금액, 시간 순서
      </Todo>
    </>
  );
}
