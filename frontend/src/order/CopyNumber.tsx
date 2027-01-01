import { useEffect, useState } from "react";
import { FOCUS } from "../ui/parts";

export function CopyNumber({ label, value }: { label: string; value: string }) {
  const [result, setResult] = useState<"done" | "manual">();
  useEffect(() => {
    if (result !== "done") return;
    const timeout = window.setTimeout(() => setResult(undefined), 4000);
    return () => clearTimeout(timeout);
  }, [result]);
  async function copy() {
    try {
      await navigator.clipboard.writeText(value);
      setResult("done");
    } catch {
      setResult("manual");
    }
  }
  return (
    <div className="flex min-h-11 flex-wrap items-center gap-x-2 text-body-14 text-gray-500">
      <span>{label}</span>
      <span className="select-all font-medium tabular-nums text-gray-900 wrap-anywhere">
        {value}
      </span>
      <button
        type="button"
        onClick={copy}
        aria-label={label + " 복사"}
        className={
          "inline-flex min-h-11 min-w-11 items-center justify-center gap-1 rounded-xl px-2 font-bold text-brand-600 hover:bg-brand-50 " +
          FOCUS
        }
      >
        <svg
          aria-hidden
          width="16"
          height="16"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth="2"
          strokeLinecap="round"
          strokeLinejoin="round"
        >
          {result === "done" ? (
            <path d="m4 12 5 5L20 6" />
          ) : (
            <>
              <rect x="8" y="8" width="13" height="13" rx="3" />
              <path d="M5 16H4a2 2 0 0 1-2-2V5a3 3 0 0 1 3-3h9a2 2 0 0 1 2 2v1" />
            </>
          )}
        </svg>
        <span role="status">{result === "done" ? "복사됨" : "복사"}</span>
      </button>
      {result === "manual" && (
        <span role="status" className="basis-full text-brand-600">
          번호를 길게 누르거나 선택해 복사해 주세요.
        </span>
      )}
    </div>
  );
}
