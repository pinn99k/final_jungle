import type { ReactNode } from "react";
import { Notice, Skeleton } from "../ui/parts";
import { LIVE_ROW, LiveStage, STAGE } from "./LiveStage";
import { useLiveBroadcasts } from "./useLiveBroadcasts";

/** 첫 화면 맨 위의 방송 자리. */
export function LiveBroadcasts() {
  const { data: broadcasts, error, refetch } = useLiveBroadcasts();

  return (
    <section aria-labelledby="live-broadcasts">
      <h2 id="live-broadcasts" className="sr-only">
        방송 중
      </h2>
      {broadcasts && broadcasts.length > 0 ? (
        <LiveStage broadcasts={broadcasts} outdated={error !== null} />
      ) : broadcasts ? (
        <Empty>
          <Notice>
            지금은 방송이 없어요. 새 방송이 시작되면 여기에 바로 나와요.
          </Notice>
        </Empty>
      ) : error ? (
        <Empty>
          <Notice onRetry={refetch}>{error.message}</Notice>
        </Empty>
      ) : (
        <Loading />
      )}
    </section>
  );
}

function Empty({ children }: { children: ReactNode }) {
  return (
    <div className="flex min-h-56 items-center justify-center rounded-xl bg-gray-100 text-balance break-keep">
      {children}
    </div>
  );
}

function Loading() {
  return (
    <div role="status">
      <span className="sr-only">방송을 불러오는 중</span>
      <div className={STAGE}>
        <Skeleton className="aspect-video max-md:-mx-4 max-md:-mt-4 max-md:rounded-none" />
        <div className="grid content-start gap-3">
          <Skeleton className="h-8" />
          <Skeleton className="h-8 w-2/3" />
          <Skeleton className="h-5 w-1/4" />
        </div>
      </div>
      <div className={`mt-20 md:mt-24 ${LIVE_ROW}`}>
        {Array.from({ length: 6 }, (_, index) => (
          <Skeleton key={index} className="aspect-4/5" />
        ))}
      </div>
    </div>
  );
}
