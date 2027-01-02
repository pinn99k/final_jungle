import type { OnModelReaction } from "../products/modelReaction";
import { useLayoutEffect, useRef, type PointerEvent } from "react";
import {
  wholeView,
  rotateView,
  stageZoomLimit,
  type ModelView,
} from "../products/modelView";

const reduced = () => matchMedia("(prefers-reduced-motion: reduce)").matches;
type Sample = { x: number; y: number; time: number };
type Drag = {
  id: number;
  start: Sample;
  pressedAt: number;
  last: Sample;
  moves: number;
  dragged: boolean;
  yaw: number;
  pitch: number;
};
const sample = (e: PointerEvent): Sample => ({
  x: e.clientX,
  y: e.clientY,
  time: e.timeStamp,
});
const distance = (a: Sample, b: Sample) => Math.hypot(a.x - b.x, a.y - b.y);

// 실제 캔버스를 한 번만 그려 이동시킨다. 손가락 좌표는 크기가 고정된 바깥 칸을 기준으로 한다.
function moveCanvas(
  item: HTMLElement,
  small: DOMRect,
  zoom: number,
  opening: boolean,
) {
  const canvas = item.querySelector("canvas");
  const large = item.getBoundingClientRect();
  if (!canvas || !large.height || !small.height || reduced()) return;
  const dx = small.left + small.width / 2 - large.left - large.width / 2;
  const dy = small.top + small.height / 2 - large.top - large.height / 2;
  const progress = (zoom - 1) / (stageZoomLimit - 1);
  const scale =
    small.height / (small.height + (large.height - small.height) * progress);
  return canvas.animate(
    [
      { transform: `translate(${dx}px,${dy}px) scale(${scale})` },
      { transform: "none" },
    ],
    {
      duration: opening ? 240 : 190,
      direction: opening ? "normal" : "reverse",
      easing: opening ? "cubic-bezier(.2,.8,.25,1)" : "cubic-bezier(.4,0,.2,1)",
    },
  );
}

export function useStageMotion(
  view: ModelView,
  enlarged: boolean,
  draw: (v: ModelView) => void,
  onReaction?: OnModelReaction,
) {
  const item = useRef<HTMLDivElement>(null);
  const slot = useRef<DOMRect>(undefined);
  const animation = useRef<Animation>(undefined);
  const frame = useRef(0);
  const drag = useRef<Drag>(undefined);
  const tap = useRef<Sample>(undefined);

  function stop() {
    cancelAnimationFrame(frame.current);
    animation.current?.cancel();
    animation.current = undefined;
  }

  useLayoutEffect(() => {
    if (!enlarged) return;
    // 전체 화면 전환으로 방송 영역이 바뀐 뒤 최종 좌표를 잰다.
    const raf = requestAnimationFrame(() => {
      if (item.current && slot.current && !animation.current)
        animation.current = moveCanvas(
          item.current,
          slot.current,
          Number(item.current.querySelector("canvas")?.dataset.zoom ?? 1),
          true,
        );
    });
    return () => {
      cancelAnimationFrame(raf);
      animation.current?.cancel();
      animation.current = undefined;
    };
  }, [enlarged]);

  useLayoutEffect(
    () => () => {
      cancelAnimationFrame(frame.current);
      animation.current?.cancel();
    },
    [],
  );

  function change(next: ModelView) {
    if (view.zoom === 1 && next.zoom > 1)
      slot.current = item.current?.getBoundingClientRect();
    if (enlarged && next.zoom === 1 && item.current && slot.current) {
      if (
        animation.current?.effect?.getTiming().direction === "reverse" &&
        animation.current.playState === "running"
      )
        return;
      stop();
      const motion = moveCanvas(item.current, slot.current, view.zoom, false);
      if (motion) {
        animation.current = motion;
        motion.onfinish = () => {
          if (animation.current === motion) {
            animation.current = undefined;
            draw(next);
          }
        };
        return;
      }
    }
    draw(next);
  }

  // 끝에서 멈칫했거나 한 번만 움직인 입력은 놓은 각도를 유지한다.
  function coast(state: Drag, now: number) {
    if (reduced() || state.moves < 2 || now - state.last.time > 75) return;
    const speed = Math.hypot(state.yaw, state.pitch);
    if (speed < 0.06) return;
    const gain = Math.min(1, 0.52 / speed);
    const start = performance.now();
    const tick = (time: number) => {
      const elapsed = Math.max(0, time - start);
      const travel = 120 * (1 - Math.exp(-elapsed / 120)) * gain;
      draw(rotateView(view, travel * state.yaw, travel * state.pitch));
      if (elapsed < 520) frame.current = requestAnimationFrame(tick);
    };
    frame.current = requestAnimationFrame(tick);
  }

  function cancel(e: PointerEvent) {
    if (drag.current?.id === e.pointerId) {
      drag.current = undefined;
      tap.current = undefined;
    }
  }

  const gestures = {
    ref: item,
    onPointerDown(e: PointerEvent) {
      if (e.button !== 0) return;
      if (!e.isPrimary || drag.current) {
        drag.current = undefined;
        tap.current = undefined;
        return;
      }
      const start = sample(e);
      drag.current = {
        id: e.pointerId,
        start,
        pressedAt: performance.now(),
        last: start,
        dragged: false,
        moves: 0,
        yaw: 0,
        pitch: 0,
      };
    },
    onPointerMove(e: PointerEvent) {
      const state = drag.current;
      if (!state || state.id !== e.pointerId) return;
      const next = sample(e);
      const dt = Math.max(8, next.time - state.last.time);
      const rect = e.currentTarget.getBoundingClientRect();
      if (!rect.width || !rect.height) return;
      const yaw = ((next.x - state.last.x) * 240) / rect.width / dt;
      const pitch = ((next.y - state.last.y) * 120) / rect.height / dt;
      state.yaw = state.moves ? (state.yaw + 2 * yaw) / 3 : yaw;
      state.pitch = state.moves ? (state.pitch + 2 * pitch) / 3 : pitch;
      state.moves++;
      state.last = next;
      if (distance(next, state.start) > 8) state.dragged = true;
    },
    onPointerUp(e: PointerEvent) {
      const state = drag.current;
      if (!state || state.id !== e.pointerId) return;
      if (!e.currentTarget.closest("[data-active]")) return cancel(e);
      const end = sample(e);
      const previous = tap.current;
      cancel(e);
      if (state.dragged || distance(end, state.start) > 8) {
        if (
          view.detail === undefined &&
          item.current?.querySelector("canvas[data-ready]")
        )
          coast(state, end.time);
        return;
      }
      // 큰 모델을 그리는 동안 대기한 시간은 길게 누른 시간에 더하지 않는다.
      if (end.time - state.pressedAt > 270) return;
      if (
        previous &&
        state.start.time - previous.time <= 330 &&
        distance(previous, end) < 26
      ) {
        if (view.detail === undefined && view.zoom === 1)
          onReaction?.("MODEL_ZOOM");
        change(
          view.detail !== undefined
            ? wholeView(view)
            : {
                ...view,
                zoom: view.zoom > 1 ? 1 : stageZoomLimit,
                x: 0,
                y: 0,
              },
        );
      } else tap.current = end;
    },
    onLostPointerCapture: cancel,
    onPointerCancel: cancel,
  };
  return { gestures, stop, change };
}
