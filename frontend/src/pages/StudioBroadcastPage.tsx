import { useCallback } from "react";
import { fetchBroadcast } from "../api/broadcasts";
import { Notice, PageTitle, Todo } from "../ui/parts";
import { useLoad } from "../ui/useLoad";

/** 쇼호스트가 방송하면서 보는 화면. */
export function StudioBroadcastPage({ id }: { id: number }) {
  const load = useCallback(() => fetchBroadcast(id), [id]);
  const { data: broadcast, error, reload } = useLoad(load);

  if (error) return <Notice onRetry={reload}>{error.message}</Notice>;
  if (!broadcast) return <Notice>불러오는 중</Notice>;
  return (
    <>
      <PageTitle>방송 진행: {broadcast.title}</PageTitle>
      <Todo flow="플로우 1. 방송 켜고 보기">카메라, 켜기, 끝내기</Todo>
      <Todo flow="플로우 7. 손동작으로 방송 진행하기">
        상품 목록과 넘기기, 손동작
      </Todo>
    </>
  );
}
