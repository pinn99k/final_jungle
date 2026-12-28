import type { ReactNode } from "react";
import { Notice } from "../ui/parts";
import { Soon } from "../ui/Soon";
import { LiveStage } from "./LiveStage";
import { LIVE_HEIGHT } from "./liveHeight";
import { useLiveBroadcasts } from "./useLiveBroadcasts";

/** 첫 화면 맨 위의 방송 자리. */
export function LiveBroadcasts({
  still = false,
}: {
  /** 영상을 틀지 않고 사진만 보인다. */
  still?: boolean;
}) {
  const { data: broadcasts, error, refetch } = useLiveBroadcasts();

  return (
    <section aria-labelledby="live-broadcasts">
      <h2 id="live-broadcasts" className="sr-only">
        방송 중
      </h2>
      {broadcasts && broadcasts.length > 0 ? (
        <LiveStage
          broadcasts={broadcasts}
          outdated={error !== null}
          still={still}
        />
      ) : (
        <Empty>
          {broadcasts ? (
            <Notice
              action={
                <Soon feature="R-207" shown>
                  지난 방송
                </Soon>
              }
            >
              지금 방송 중인 방송이 없어요.
            </Notice>
          ) : error ? (
            <Notice onRetry={refetch}>{error.message}</Notice>
          ) : (
            <p role="status">불러오는 중</p>
          )}
        </Empty>
      )}
    </section>
  );
}

function Empty({ children }: { children: ReactNode }) {
  return (
    <div
      className={`${LIVE_HEIGHT} flex items-center justify-center rounded-xl bg-gray-100 text-body-14`}
    >
      {children}
    </div>
  );
}
