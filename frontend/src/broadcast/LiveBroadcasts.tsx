import { Notice } from "../ui/parts";
import { DemoStage } from "./DemoStage";
import { LiveStage } from "./LiveStage";
import { STAGE_CARD, StageFrame, StagePanel, StageProduct } from "./StageParts";
import { useLiveBroadcasts } from "./useLiveBroadcasts";

/** 첫 화면의 맨 위. 켜진 방송이 없으면 같은 자리에 모의 방송을 둔다. */
export function LiveBroadcasts() {
  const { data: broadcasts, error, refetch } = useLiveBroadcasts();

  if (broadcasts?.length === 0 && !error) return <DemoStage />;
  return (
    <section aria-labelledby="live-broadcasts">
      <h2 id="live-broadcasts" className="sr-only">
        방송 중
      </h2>
      {broadcasts?.length ? (
        <LiveStage broadcasts={broadcasts} outdated={error !== null} />
      ) : (
        <StageFrame>
          <div className={`relative ${STAGE_CARD}`}>
            <span className="stage-screen block bg-gray-100" />
            <StageProduct />
            <div className="absolute inset-0 grid place-items-center">
              {error ? (
                <div className="mx-4 rounded-2xl bg-white">
                  <Notice onRetry={refetch}>
                    <b
                      role="status"
                      className="mb-1 block text-title-16 text-gray-900"
                    >
                      방송 목록을 불러오지 못했어요
                    </b>
                    {error.message}
                  </Notice>
                </div>
              ) : (
                <p
                  role="status"
                  className="flex items-center gap-3 text-body-15 font-semibold text-gray-500"
                >
                  <span className="size-5 rounded-full border-2 border-gray-300 border-t-brand-600 motion-safe:animate-spin" />
                  방송을 불러오고 있어요
                </p>
              )}
            </div>
          </div>
          <StagePanel title="방송 중" label="방송 중인 목록">
            {[0, 1, 2, 3].map((row) => (
              <li
                key={row}
                aria-hidden="true"
                className="h-20 shrink-0 rounded-xl bg-white max-lg:w-70 max-lg:max-w-[85%]"
              />
            ))}
          </StagePanel>
        </StageFrame>
      )}
    </section>
  );
}
