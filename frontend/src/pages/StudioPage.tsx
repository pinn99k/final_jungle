import { Link, useParams } from "react-router";
import { useBroadcast, useUpdateBroadcast } from "../api/broadcasts";
import { Button } from "../components/Button";
import { ConfirmDialog } from "../components/ConfirmDialog";
import { LiveBadge } from "../components/LiveBadge";
import { ChatPanel } from "../live/ChatPanel";
import { ProductQueue } from "../live/ProductQueue";
import { WarningCard } from "../live/WarningCard";
import type { Connection } from "../live/realtime";
import { useLiveStore } from "../live/store";
import { useLiveConnection } from "../live/useLiveConnection";

const stageTexts = {
  SCHEDULED: "방송 시작 전이에요.",
  LIVE: "송출 화면 자리 (카메라 · 마이크)",
  ENDED: "방송이 끝났어요.",
};

export function StudioPage() {
  const { id = "" } = useParams();
  const { data: broadcast, error, isLoading } = useBroadcast(id);
  const { mutate: update, error: updateError } = useUpdateBroadcast(id);
  // 방송 정보가 없으면(예시 실행이 아니면) 송출 자리만 보인다.
  const status = broadcast?.status ?? "LIVE";
  const live = broadcast?.status === "LIVE";
  // 방송 정보를 아직 못 받는 실제 실행(#92)에서도 연결은 열어 둔다.
  const onAir = !isLoading && status === "LIVE";
  useLiveConnection(id, onAir, "host");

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
                <Button variant="danger" className="shrink-0">
                  방송 종료
                </Button>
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
        <EngineWarnings onAir={onAir} />
        <div className="order-3 flex h-80 shrink-0 lg:order-none lg:h-auto lg:min-h-0 lg:flex-1 lg:shrink">
          <ChatPanel />
        </div>
      </div>
    </div>
  );
}

function EngineWarnings({ onAir }: { onAir: boolean }) {
  const warnings = useLiveStore((state) => state.warnings);
  const connection = useLiveStore((state) => state.connection);
  // 받지 못하는 동안 "경고가 없어요"가 보이면 쇼호스트가 문제없다고 착각한다.
  const receiving = !onAir || connection === "member";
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
      {!receiving && <NotReceiving connection={connection} />}
      <div role="log" className="flex min-h-0 flex-col gap-3 overflow-y-auto">
        {warnings.toReversed().map((warning) => (
          <WarningCard key={warning.id} warning={warning} />
        ))}
        {receiving && warnings.length === 0 && (
          <p className="border border-dark-line p-4 text-sm text-dark-muted">
            지금은 경고가 없어요.
          </p>
        )}
      </div>
    </section>
  );
}

function NotReceiving({ connection }: { connection: Connection }) {
  if (connection === "connecting") {
    return (
      <p className="border border-dark-line p-4 text-sm text-dark-muted">
        경고를 받을 준비를 하고 있어요.
      </p>
    );
  }
  return (
    <div
      role="alert"
      className="border border-dark-warning bg-dark-warning-soft p-4 text-sm"
    >
      <p className="font-bold">경고를 받지 못하고 있어요.</p>
      {connection === "lost" ? (
        <p>다시 연결하는 중이에요.</p>
      ) : (
        // 이 화면을 떠나면 송출이 멈추므로 새 탭에서 로그인한다. 돌아오면 저절로 다시 연결된다.
        <Link
          to="/login"
          target="_blank"
          className="flex min-h-11 items-center underline"
        >
          로그인이 필요해요. 새 탭에서 로그인하기
        </Link>
      )}
    </div>
  );
}
