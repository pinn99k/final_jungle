import { useCallback, useState } from "react";
import { fetchBroadcast } from "../api/broadcasts";
import { ChatArea } from "../broadcast/ChatArea";
import { ProductArea } from "../broadcast/ProductArea";
import { VideoArea } from "../broadcast/VideoArea";
import { useLive, useNews } from "../live/useLive";
import { Notice, PageTitle } from "../ui/parts";
import { useLoad } from "../ui/useLoad";

/** 방송 화면. 여러 플로우가 함께 만들므로 영상, 상품, 채팅을 서로 다른 파일로 나눴다. */
export function BroadcastPage({ id }: { id: number }) {
  const live = useLive(id);
  const load = useCallback(() => fetchBroadcast(id), [id]);
  const {
    data: loaded,
    error,
    reload,
  } = useLoad(
    load,
    // 듣기 시작한 뒤에 다시 읽어야 그 사이에 바뀐 것을 놓치지 않는다.
    live.listening,
  );

  // 끝난 방송은 다시 켜지지 않는다. 모두가 한꺼번에 다시 읽지 않게 소식만으로 바꾼다.
  const [ended, setEnded] = useState(false);
  useNews(live, "BROADCAST_ENDED", () => setEnded(true));
  const broadcast =
    loaded && ended ? { ...loaded, status: "ENDED" as const } : loaded;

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
