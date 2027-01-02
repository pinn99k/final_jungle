import { useEffectEvent, useLayoutEffect, useState } from "react";

/** 세는 동안에는 시청자에게 영상과 음성이 나가지 않는다. 탭을 숨겨 둔 채로 시작하지 않는다. */
export function StartCountdown({
  stream,
  onCancel,
  onReady,
}: {
  stream: MediaStream;
  onCancel: () => void;
  onReady: () => void;
}) {
  const [left, setLeft] = useState(3);
  const cancel = useEffectEvent(onCancel);
  const ready = useEffectEvent(onReady);
  useLayoutEffect(() => {
    const hide = () => {
      if (document.hidden) cancel();
    };
    const escape = (event: KeyboardEvent) => {
      if (event.key === "Escape") cancel();
    };
    document.addEventListener("visibilitychange", hide);
    document.addEventListener("keydown", escape);
    let seconds = 3;
    const timer = window.setInterval(() => {
      seconds--;
      if (seconds > 0) {
        setLeft(seconds);
        return;
      }
      window.clearInterval(timer);
      if (
        document.hidden ||
        stream
          .getTracks()
          .some((t) => t.readyState !== "live" || t.muted || !t.enabled)
      )
        cancel();
      else ready();
    }, 1000);
    return () => {
      window.clearInterval(timer);
      document.removeEventListener("visibilitychange", hide);
      document.removeEventListener("keydown", escape);
    };
  }, [stream]);
  return (
    <div
      role="status"
      className="pointer-events-none absolute inset-0 z-10 grid place-items-center bg-gray-900/30"
    >
      <span className="grid size-20 place-items-center rounded-full bg-gray-900/80 text-5xl font-extrabold text-white tabular-nums shadow-float lg:size-28 lg:text-6xl">
        <span className="sr-only">방송 시작까지 </span>
        {left}
        <span className="sr-only">초</span>
      </span>
    </div>
  );
}
