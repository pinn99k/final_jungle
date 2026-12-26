import type { Broadcast, BroadcastStatus } from "../api/broadcasts";
import { Todo } from "../ui/parts";
import { LivePlayer } from "./LivePlayer";

const MESSAGE: Record<BroadcastStatus, string> = {
  SCHEDULED: "아직 시작하지 않았어요",
  LIVE: "방송 중이에요. 영상은 아직 없어요",
  ENDED: "방송이 끝났어요",
};

/** 영상 자리. */
export function VideoArea({ broadcast }: { broadcast: Broadcast }) {
  return (
    <section aria-label="영상">
      {broadcast.playbackUrl ? (
        <LivePlayer key={broadcast.playbackUrl} url={broadcast.playbackUrl} />
      ) : (
        <p className="mb-3 flex aspect-video items-center justify-center rounded-lg bg-neutral-900 text-white">
          {MESSAGE[broadcast.status]}
        </p>
      )}
      <Todo flow="플로우 2. 놓친 설명 장면 보기">
        지난 장면으로 갔다가 지금 방송으로 돌아오기
      </Todo>
      <Todo flow="플로우 3. 위험한 말이 나오면 방송 끝내기">
        끝난 이유 알리기
      </Todo>
    </section>
  );
}
