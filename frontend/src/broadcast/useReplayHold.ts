import { useEffect, useRef, useState, type PointerEvent } from "react";
import type { PlayerProps } from "./usePlayback";

export function useReplayHold(
  { player, replay, state }: PlayerProps,
  disabled: boolean,
  tap: (e: PointerEvent<HTMLDivElement>) => void,
) {
  const [fast, setFast] = useState(false);
  const hold = useRef<{
    id: number;
    x: number;
    y: number;
    timer: number;
    restore?: () => void;
  }>(undefined);
  function release() {
    const h = hold.current;
    if (!h) return false;
    hold.current = undefined;
    clearTimeout(h.timer);
    if (h.restore) {
      h.restore();
      setFast(false);
      return true;
    }
    return false;
  }
  const allowed = replay && state === "playing" && !disabled;
  useEffect(() => {
    if (!allowed) return;
    const stop = () => {
      release();
    };
    window.addEventListener("blur", stop);
    document.addEventListener("visibilitychange", stop);
    return () => {
      window.removeEventListener("blur", stop);
      document.removeEventListener("visibilitychange", stop);
      stop();
    };
  }, [allowed]);
  type Event = PointerEvent<HTMLDivElement>;
  return {
    fast,
    surface: {
      onPointerDown(e: Event) {
        if (!allowed || !e.isPrimary || e.button !== 0) return;
        release();
        const p = player.current;
        if (!p) return;
        e.currentTarget.setPointerCapture(e.pointerId);
        const timer = window.setTimeout(() => {
          const h = hold.current;
          if (!h || p !== player.current || p.isPaused()) return;
          const speed = p.getPlaybackRate();
          h.restore = () => {
            if (p === player.current) p.setPlaybackRate(speed);
          };
          p.setPlaybackRate(2);
          setFast(true);
        }, 420);
        hold.current = { id: e.pointerId, x: e.clientX, y: e.clientY, timer };
      },
      onPointerMove(e: Event) {
        const h = hold.current;
        if (
          h?.id === e.pointerId &&
          !h.restore &&
          Math.hypot(h.x - e.clientX, h.y - e.clientY) > 12
        )
          release();
      },
      onPointerCancel: release,
      onLostPointerCapture: release,
      onContextMenu(e: React.MouseEvent) {
        if (allowed) e.preventDefault();
      },
      onPointerUp(e: Event) {
        if (!e.isPrimary || (allowed && !hold.current)) return;
        if (!release()) tap(e);
      },
    },
  };
}
