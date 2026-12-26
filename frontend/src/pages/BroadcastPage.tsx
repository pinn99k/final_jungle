import { useCallback } from "react";
import { fetchBroadcast } from "../api/broadcasts";
import { ChatArea } from "../broadcast/ChatArea";
import { ProductArea } from "../broadcast/ProductArea";
import { VideoArea } from "../broadcast/VideoArea";
import { useLive } from "../live/useLive";
import { Notice, PageTitle } from "../ui/parts";
import { useLoad } from "../ui/useLoad";

/** 방송 화면. 여러 플로우가 함께 만들므로 영상, 상품, 채팅을 서로 다른 파일로 나눴다. */
export function BroadcastPage({ id }: { id: number }) {
  const live = useLive(id);
  const load = useCallback(() => fetchBroadcast(id), [id]);
  const {
    data: broadcast,
    error,
    reload,
  } = useLoad(
    load,
    // 듣기 시작한 뒤에 다시 읽어야 그 사이에 바뀐 것을 놓치지 않는다.
    live.listening,
  );

  if (!broadcast) {
    if (error?.code === "NOT_FOUND") return <Notice>없는 방송이에요.</Notice>;
    if (error) return <Notice onRetry={reload}>{error.message}</Notice>;
    return <Notice>불러오는 중</Notice>;
  }
  return (
    <>
      <PageTitle>{broadcast.title}</PageTitle>
      {live.connection === "lost" && (
        <p role="status" className="mb-3 text-sm text-amber-700">
          다시 연결하는 중이에요
        </p>
      )}
      <div className="grid gap-4 md:grid-cols-2">
        <VideoArea broadcast={broadcast} />
        <div>
          <ProductArea broadcast={broadcast} live={live} />
          <ChatArea broadcast={broadcast} live={live} />
        </div>
      </div>
    </>
  );
}
