import { PlayIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";

/** 저절로 도는 예고편을 멈추거나 다시 튼다. */
export function PreviewToggle({
  paused,
  setPaused,
  className,
}: {
  paused: boolean;
  setPaused: (paused: boolean) => void;
  className: string;
}) {
  return (
    <button
      type="button"
      onClick={() => setPaused(!paused)}
      className={`flex min-h-11 items-center gap-1.5 rounded-xl px-3 text-caption-13 font-bold text-brand-600 motion-safe:transition-colors md:text-body-14 ${FOCUS} ${className}`}
    >
      {paused ? (
        <PlayIcon className="size-4" />
      ) : (
        <span aria-hidden className="mx-1 h-3 w-2 border-x-[3px]" />
      )}
      미리보기 {paused ? "재생" : "멈춤"}
    </button>
  );
}
