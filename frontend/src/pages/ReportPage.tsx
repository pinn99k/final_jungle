import { useQuery } from "@tanstack/react-query";
import { broadcastQuery } from "../api/queries";
import { Notice, PageTitle, Todo } from "../ui/parts";

export function ReportPage({ id }: { id: number }) {
  const { data: broadcast, error, refetch } = useQuery(broadcastQuery(id));

  if (error) return <Notice onRetry={refetch}>{error.message}</Notice>;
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
