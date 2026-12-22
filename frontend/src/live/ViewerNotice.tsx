import { TriangleAlert } from "lucide-react";
import { useLiveStore } from "./store";

const tones = {
  caution: { box: "bg-dark-warning-soft", text: "text-dark-warning" },
  correction: { box: "bg-dark-danger-soft", text: "text-dark-danger" },
};

// 같은 안내라도 구매한 사람에게는 정정, 아직 안 산 사람에게는 주의로 보인다.
// 최근 안내부터 보여 주고, 확인을 누르면 그 전 안내가 나온다.
export function ViewerNotice() {
  const alerts = useLiveStore((state) => state.alerts);
  const purchased = useLiveStore((state) => state.purchased);
  const confirmAlert = useLiveStore((state) => state.confirmAlert);
  const alert = alerts.at(-1);
  if (!alert) return null;

  const tone = purchased ? tones.correction : tones.caution;
  return (
    <section
      role="status"
      className={`flex items-center gap-3 p-4 text-sm ${tone.box}`}
    >
      <TriangleAlert
        size={18}
        strokeWidth={1.5}
        aria-hidden
        className={`shrink-0 ${tone.text}`}
      />
      <div className="flex min-w-0 flex-1 flex-col gap-1">
        <h2 className={`font-bold ${tone.text}`}>
          {purchased ? "정정 안내" : "주의 안내"}
          {alerts.length > 1 && (
            <span className="ml-2 font-normal text-dark-text">
              확인할 안내 {alerts.length}개
            </span>
          )}
        </h2>
        <p>{purchased ? alert.buyerMessage : alert.viewerMessage}</p>
      </div>
      <button
        type="button"
        onClick={() => confirmAlert(alert.id)}
        className="min-h-11 shrink-0 bg-dark-text px-4 font-bold text-dark-bg"
      >
        확인
      </button>
    </section>
  );
}
