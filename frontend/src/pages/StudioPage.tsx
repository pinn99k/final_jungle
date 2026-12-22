import { useEffect } from "react";
import { useParams } from "react-router";
import { sampleEvents, sampleWarnings } from "../api/sample";
import { ChatPanel } from "../live/ChatPanel";
import { useLiveStore } from "../live/store";
import { type HostWarning, WarningCard } from "../live/WarningCard";

const isSample = import.meta.env.MODE === "sample";

// 경고를 받는 형식은 #93에서 정한다. 그 전에는 예시 실행에서만 카드가 보인다.
const warnings: HostWarning[] = isSample ? sampleWarnings : [];

export function StudioPage() {
  const { id = "" } = useParams();

  useEffect(() => {
    const { receive, reset } = useLiveStore.getState();
    if (isSample) sampleEvents.forEach(receive);
    return reset;
  }, [id]);

  return (
    <div className="flex h-full gap-5 p-6">
      <h1 className="sr-only">방송 스튜디오</h1>
      <div className="flex min-w-0 flex-1 flex-col gap-5">
        <div className="flex min-h-0 flex-1 items-center justify-center bg-black text-sm text-dark-muted">
          송출 화면 자리 (카메라 · 마이크)
        </div>
        <div className="flex h-40 shrink-0 items-center justify-center border border-dark-line text-sm text-dark-muted">
          진행 상품 자리
        </div>
      </div>
      <div className="flex w-[360px] shrink-0 flex-col gap-5">
        <section
          aria-label="관리 엔진 경고"
          className="flex max-h-1/2 shrink-0 flex-col gap-3"
        >
          <h2 className="font-bold">
            관리 엔진
            {warnings.length > 0 && (
              <span className="ml-2 text-sm text-dark-danger">
                경고 {warnings.length}
              </span>
            )}
          </h2>
          <div
            role="log"
            className="flex min-h-0 flex-col gap-3 overflow-y-auto"
          >
            {warnings.map((warning) => (
              <WarningCard key={warning.id} warning={warning} />
            ))}
            {warnings.length === 0 && (
              <p className="border border-dark-line p-4 text-sm text-dark-muted">
                받은 경고가 없어요.
              </p>
            )}
          </div>
        </section>
        <ChatPanel />
      </div>
    </div>
  );
}
