import { useEffect } from "react";
import { useParams } from "react-router";
import { useBroadcast, useUpdateBroadcast } from "../api/broadcasts";
import { isSample } from "../api/isSample";
import { sampleEvents, sampleWarnings } from "../api/sample";
import { Button } from "../components/Button";
import { ConfirmDialog } from "../components/ConfirmDialog";
import { LiveBadge } from "../components/LiveBadge";
import { ChatPanel } from "../live/ChatPanel";
import { ProductQueue } from "../live/ProductQueue";
import { WarningCard } from "../live/WarningCard";
import { useLiveStore } from "../live/store";

const stageTexts = {
  SCHEDULED: "방송 시작 전이에요.",
  LIVE: "송출 화면 자리 (카메라 · 마이크)",
  ENDED: "방송이 끝났어요.",
};

export function StudioPage() {
  const { id = "" } = useParams();
  const { data: broadcast, error } = useBroadcast(id);
  const { mutate: update, error: updateError } = useUpdateBroadcast(id);
  // 방송 정보가 없으면(예시 실행이 아니면) 송출 자리만 보인다.
  const status = broadcast?.status ?? "LIVE";

  // 실시간 연결(#94)을 붙이면 이 자리를 바꾼다.
  const live = broadcast?.status === "LIVE";
  useEffect(() => {
    if (!isSample || !live) return;
    const { receive, reset } = useLiveStore.getState();
    sampleEvents.concat(sampleWarnings).forEach(receive);
    return reset;
  }, [id, live]);

  if (error) {
    return (
      <p role="alert" className="p-8">
        {error.message}
      </p>
    );
  }
  // 넓은 화면은 두 칸, 좁은 화면은 송출 → 경고 → 상품 → 채팅 순서로 한 칸이다.
  return (
    <div className="flex h-full flex-col gap-5 overflow-y-auto p-4 lg:flex-row lg:overflow-hidden lg:p-6">
      <div className="contents lg:flex lg:min-w-0 lg:flex-1 lg:flex-col lg:gap-5">
        <header className="flex shrink-0 items-center justify-between gap-3">
          <div className="flex min-w-0 items-center gap-3">
            {live && <LiveBadge />}
            <h1 className="truncate text-lg font-bold">
              {broadcast?.title ?? "방송 스튜디오"}
            </h1>
          </div>
          {status === "SCHEDULED" && (
            <Button
              className="shrink-0"
              onClick={() => update({ status: "LIVE" })}
            >
              방송 시작
            </Button>
          )}
          {live && (
            <ConfirmDialog
              trigger={
                <Button className="shrink-0 bg-danger">방송 종료</Button>
              }
              title="방송을 끝낼까요?"
              description="끝내면 시청자 화면도 바로 종료되고 다시 시작할 수 없어요."
              confirmLabel="방송 종료"
              onConfirm={() => update({ status: "ENDED" })}
            />
          )}
        </header>
        {updateError && (
          <p role="alert" className="text-sm text-dark-danger">
            {updateError.message}
          </p>
        )}
        <div className="flex aspect-video shrink-0 items-center justify-center bg-black text-sm text-dark-muted lg:aspect-auto lg:min-h-0 lg:flex-1 lg:shrink">
          {stageTexts[status]}
        </div>
        <section className="order-2 flex flex-col gap-3 lg:order-none lg:max-h-1/2 lg:overflow-y-auto">
          <h2 className="font-bold">진행 상품</h2>
          {broadcast ? (
            <ProductQueue
              broadcast={broadcast}
              onFeature={
                status === "ENDED"
                  ? undefined
                  : (featuredProductId) => update({ featuredProductId })
              }
            />
          ) : (
            <p className="text-sm text-dark-muted">
              진행 상품은 준비 중이에요.
            </p>
          )}
        </section>
      </div>
      <div className="contents lg:flex lg:w-[360px] lg:shrink-0 lg:flex-col lg:gap-5">
        <EngineWarnings />
        <div className="order-3 flex h-80 shrink-0 lg:order-none lg:h-auto lg:min-h-0 lg:flex-1 lg:shrink">
          <ChatPanel />
        </div>
      </div>
    </div>
  );
}

function EngineWarnings() {
  const warnings = useLiveStore((state) => state.warnings);
  return (
    <section
      aria-label="관리 엔진 경고"
      className="order-1 flex shrink-0 flex-col gap-3 lg:order-none lg:max-h-1/2"
    >
      <h2 className="font-bold">
        관리 엔진
        {warnings.length > 0 && (
          <span className="ml-2 text-sm text-dark-danger">
            경고 {warnings.length}
          </span>
        )}
      </h2>
      <div role="log" className="flex min-h-0 flex-col gap-3 overflow-y-auto">
        {warnings.toReversed().map((warning) => (
          <WarningCard key={warning.id} warning={warning} />
        ))}
        {warnings.length === 0 && (
          <p className="border border-dark-line p-4 text-sm text-dark-muted">
            지금은 경고가 없어요.
          </p>
        )}
      </div>
    </section>
  );
}
