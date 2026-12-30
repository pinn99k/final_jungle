import { Notice } from "../ui/parts";
import { DemoStage } from "./DemoStage";
import { LiveStage } from "./LiveStage";
import { useLiveBroadcasts } from "./useLiveBroadcasts";

/** 첫 화면과 검색 결과가 비었을 때의 추천 방송. */
export function LiveBroadcasts() {
  const { data: broadcasts, error, refetch } = useLiveBroadcasts();
  if (broadcasts?.length)
    return <LiveStage broadcasts={broadcasts} outdated={error !== null} />;
  if (broadcasts && !error) return <DemoStage />;
  return (
    <section aria-label="방송 목록" className="market-wait">
      {error ? (
        <Notice onRetry={refetch}>
          {error.message || "방송 목록을 불러오지 못했어요."}
        </Notice>
      ) : (
        <p role="status">방송을 불러오고 있어요</p>
      )}
    </section>
  );
}
