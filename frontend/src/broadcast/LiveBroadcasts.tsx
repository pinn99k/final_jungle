import type { ReactNode } from "react";
import { Notice, Skeleton } from "../ui/parts";
import { LiveStage, ROW, WALL } from "./LiveStage";
import { useLiveBroadcasts } from "./useLiveBroadcasts";

/** 첫 화면 맨 위의 방송 자리. 화면 폭을 다 쓰는 어두운 띠다. */
export function LiveBroadcasts({
  still = false,
}: {
  /** 영상을 틀지 않고 사진만 보인다. */
  still?: boolean;
}) {
  const { data: broadcasts, error, refetch } = useLiveBroadcasts();

  return (
    <section
      aria-labelledby="live-broadcasts"
      className="dark scheme-dark bg-dark-bg text-dark-text"
    >
      <div className="mx-auto max-w-360 px-4 pt-2 pb-8 md:px-8 md:pt-6 md:pb-12">
        <h2 id="live-broadcasts" className="sr-only">
          방송 중
        </h2>
        {broadcasts && broadcasts.length > 0 ? (
          <LiveStage
            broadcasts={broadcasts}
            outdated={error !== null}
            still={still}
          />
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
      </div>
    </section>
  );
}

function Empty({ children }: { children: ReactNode }) {
  return (
    <div className="flex min-h-56 items-center justify-center rounded-xl bg-dark-panel">
      {children}
    </div>
  );
}

/** 넷이 넘는 방송이 왔을 때와 높이가 같다. 아래의 상품이 밀리지 않게 하려는 것이다. */
function Loading() {
  return (
    <div role="status">
      <span className="sr-only">방송을 불러오는 중</span>
      <div className={WALL}>
        <div className="flex flex-col max-lg:col-span-2 lg:row-span-2">
          <Skeleton className="aspect-video rounded-xl lg:aspect-auto lg:flex-1" />
          <span className="h-45.25 sm:h-29.25 lg:hidden" />
        </div>
        {[0, 1].map((index) => (
          <div key={index}>
            <Skeleton className="aspect-video rounded-xl" />
            <span className="block h-22.25 lg:h-17.25" />
          </div>
        ))}
      </div>
      <div className="mt-8 lg:mt-10">
        <span className="mb-3 block text-heading-20 md:text-heading-24">
          <Skeleton className="h-[1lh] w-48" />
        </span>
        <div className={ROW}>
          {Array.from({ length: 4 }, (_, index) => (
            <div key={index}>
              <Skeleton className="aspect-video" />
              <span className="block h-23.5" />
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}
