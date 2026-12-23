import { TriangleAlert } from "lucide-react";
import { type HostWarning, useLiveStore } from "./store";

// 방송 중에 곁눈으로 읽는 카드라 한 말 → 이유 → 바꿔 말할 표현 순서로 둔다.
export function WarningCard({ warning }: { warning: HostWarning }) {
  const confirm = useLiveStore((state) => state.confirm);
  return (
    <article className="flex flex-col gap-3 border border-l-3 border-dark-danger bg-dark-panel p-4">
      <h3 className="flex items-start gap-2 text-sm font-bold">
        <TriangleAlert
          size={18}
          strokeWidth={1.5}
          aria-hidden
          className="mt-0.5 shrink-0 text-dark-danger"
        />
        <span>
          <span className="mr-2 text-dark-danger">위반</span>
          {warning.reason}
        </span>
      </h3>
      <p className="bg-dark-bg px-3 py-2 text-lg font-bold">
        “{warning.quote}”
      </p>
      <div className="flex flex-col gap-1">
        <p className="text-xs text-dark-muted">이렇게 바꿔 말해 보세요</p>
        <p>“{warning.suggestion}”</p>
      </div>
      <button
        type="button"
        onClick={() => confirm(warning.id)}
        className="min-h-11 bg-dark-text px-4 font-bold text-dark-bg"
      >
        확인
      </button>
    </article>
  );
}
