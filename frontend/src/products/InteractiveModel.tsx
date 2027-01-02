import { useEffect, useEffectEvent, useLayoutEffect, useRef } from "react";
import { FOCUS } from "../ui/parts";
import { reportGesture, type OnModelReaction } from "./modelReaction";
import { motionResolution } from "./motionResolution";
import { openRenderer } from "./openRenderer";
import { sampleLight, type ProductLight } from "./productLight";
import type { ProductModel } from "./model";
import {
  detailView,
  initialView,
  rotateView,
  stageZoomLimit,
  zoomView,
  type ModelView,
} from "./modelView";

type Props = {
  onReaction?: OnModelReaction;
  mesh: ProductModel | undefined;
  onEngage?: () => ModelView | undefined;
  stage?: boolean;
  view: ModelView;
  onChange: (view: ModelView) => void;
  onError: () => void;
  onReady?: () => void;
  focus?: boolean;
  label: string;
  className: string;
};

type Point = { x: number; y: number };

export function InteractiveModel({
  mesh,
  onEngage,
  onReaction,
  stage = false,
  view,
  onChange,
  onError,
  onReady,
  focus,
  label,
  className,
}: Props) {
  const canvas = useRef<HTMLCanvasElement>(null);
  const pointers = useRef(new Map<number, Point>());
  const current = useRef(view);
  const gestureStart = useRef<ModelView | undefined>(undefined);
  const keyStart = useRef<ModelView | undefined>(undefined);
  const requestDraw = useRef<(immediate: boolean) => void>(undefined);
  const waitingForInput = onEngage !== undefined;
  const wasWaiting = useRef(waitingForInput);
  const fail = useEffectEvent(onError);
  const ready = useEffectEvent(() => onReady?.());
  const { yaw, pitch, zoom, x, y, detail } = view;
  const enlarged = stage && zoom > 1 && !waitingForInput;
  const wasEnlarged = useRef(enlarged);

  // 남은 방송 시간이나 채팅이 바뀐 것만으로는 다시 그리지 않는다.
  useLayoutEffect(() => {
    current.current = { yaw, pitch, zoom, x, y, detail };
    // 첫 조작이나 캔버스 크기가 바뀔 때 이전 프레임이 늘어나 보이지 않게 한다.
    requestDraw.current?.(
      (wasWaiting.current && !waitingForInput) ||
        wasEnlarged.current !== enlarged,
    );
    wasWaiting.current = waitingForInput;
    wasEnlarged.current = enlarged;
  }, [yaw, pitch, zoom, x, y, detail, waitingForInput, enlarged]);

  // 두 손가락의 이동 이벤트가 같은 프레임에 와도 첫 번째 이동을 보존한다.
  function change(next: ModelView) {
    if (stage && next.zoom > 1) {
      // 전체 화면 버튼에 포커스가 남으면 재생 막대가 받침을 가린다.
      if (
        document.activeElement !== document.body &&
        canvas.current !== document.activeElement
      )
        canvas.current?.focus({ preventScroll: true });
      if (next.detail === undefined)
        next = {
          ...next,
          x: 0,
          y: 0,
          zoom: Math.min(stageZoomLimit, next.zoom),
        };
    }
    current.current = next;
    onChange(next);
  }
  function begin() {
    if (!onEngage || pointers.current.size) return current.current;
    const start = onEngage();
    // 첫 이동이 부모의 렌더링보다 먼저 와도 시작 각도를 잃지 않는다.
    if (start) current.current = start;
    return start;
  }
  const wheel = useEffectEvent((event: WheelEvent) => {
    if (event.altKey || event.metaKey || event.ctrlKey || !event.deltaY) return;
    event.preventDefault();
    const rect = canvas.current!.getBoundingClientRect();
    if (!rect.width || !rect.height) return;
    const step = event.deltaMode === 0 ? 0.002 : 0.08;
    const prev = begin();
    if (!prev) return;
    const resize = prev.detail === undefined ? zoomView : detailView;
    const next = resize(
      prev,
      (prev.detail ?? prev.zoom) * Math.exp(-step * event.deltaY),
      {
        x: (event.clientX - rect.left) / rect.width - 0.5,
        y: (event.clientY - rect.top) / rect.height - 0.5,
      },
    );
    if (next.zoom !== prev.zoom || next.detail !== prev.detail) {
      change(next);
      if (canvas.current?.dataset.ready)
        reportGesture(prev, current.current, onReaction);
    }
  });

  useEffect(() => {
    const el = canvas.current!;
    const onWheel = (event: WheelEvent) => wheel(event);
    el.addEventListener("wheel", onWheel, { passive: false });
    return () => el.removeEventListener("wheel", onWheel);
  }, []);

  useEffect(() => {
    if (!mesh) return;
    const el = canvas.current!;
    if (focus) el.focus({ preventScroll: true });
    const controller = new AbortController();
    let renderer: Awaited<ReturnType<typeof openRenderer>> | undefined;
    let first = true;
    let light: ProductLight = "neutral";
    let frame = 0;
    let probe = 0;
    let restore: number | undefined;
    const quality = motionResolution();
    const adaptive = stage && navigator.maxTouchPoints > 0;

    function restoreAfterMotion() {
      // 느린 기기에서 한 프레임이 복원 대기 시간보다 길어도, 손을 떼기 전까지는 같은 조작이다.
      if (pointers.current.size || frame) {
        restore = window.setTimeout(restoreAfterMotion, 280);
        return;
      }
      const reduced = quality.scale < 1;
      quality.reset();
      if (reduced) draw(true);
    }

    function measure(start: number) {
      clearTimeout(restore);
      if (probe) return;
      probe = requestAnimationFrame(() => {
        probe = 0;
        quality.sample(performance.now() - start);
        restore = window.setTimeout(restoreAfterMotion, 280);
      });
    }

    const draw = (restoring = false) => {
      frame = 0;
      try {
        if (!renderer) return;
        const start = performance.now();
        if (!renderer.draw(current.current, stage, light, quality.scale))
          return;
        if (first) {
          first = false;
          if (stage) {
            light = sampleLight(el);
            el.dataset.light = light;
          }
          el.dataset.ready = "true";
          ready();
        } else if (adaptive && !restoring) measure(start);
      } catch {
        fail();
      }
    };
    const schedule = () => {
      if (!frame && renderer) frame = requestAnimationFrame(() => draw());
    };
    requestDraw.current = (immediate) => {
      if (!immediate) return schedule();
      cancelAnimationFrame(frame);
      draw();
    };
    const resize = new ResizeObserver(schedule);
    resize.observe(el);
    const lost = () => fail();
    el.addEventListener("webglcontextlost", lost);
    const { signal } = controller;
    openRenderer(el, mesh, signal).then(
      (result) => {
        if (signal.aborted) return result.dispose();
        renderer = result;
        schedule();
      },
      () => {
        if (!signal.aborted) fail();
      },
    );
    return () => {
      delete el.dataset.ready;
      delete el.dataset.light;
      controller.abort();
      el.removeEventListener("webglcontextlost", lost);
      renderer?.dispose();
      resize.disconnect();
      cancelAnimationFrame(frame);
      cancelAnimationFrame(probe);
      clearTimeout(restore);
      requestDraw.current = undefined;
    };
  }, [mesh, focus, stage]);

  function release({ pointerId, type }: { pointerId: number; type: string }) {
    if (!pointers.current.delete(pointerId)) return;
    if (type !== "pointerup") gestureStart.current = undefined;
    if (pointers.current.size) return;
    const start = gestureStart.current;
    gestureStart.current = undefined;
    if (start && canvas.current?.dataset.ready)
      reportGesture(start, current.current, onReaction);
  }

  return (
    <canvas
      ref={canvas}
      tabIndex={0}
      aria-label={label}
      aria-description={
        detail !== undefined
          ? "부분 확대 중입니다. 끌거나 방향키로 이동하고 두 손가락, 휠, 더하기와 빼기 키로 크기를 조절합니다. 두 번 누르면 전체 상품이 보입니다."
          : stage
            ? "끌거나 방향키로 돌리고 두 번 누르면 확대하거나 원래 크기로 돌아갑니다. 두 손가락이나 휠, 더하기와 빼기 키로도 크기를 조절합니다. 정면, 측면, 후면을 선택할 수 있습니다. Home 키로 정면과 크기를 초기화합니다."
            : "드래그나 방향키로 돌리고, 휠이나 두 손가락, 더하기와 빼기 키로 확대하거나 축소합니다. 확대 후에는 Shift를 누른 채 끌거나 두 손가락으로 이동합니다. Home 키로 정면을 봅니다."
      }
      className={`${className} touch-none cursor-grab select-none active:cursor-grabbing ${FOCUS}`}
      data-yaw={view.yaw}
      data-pitch={view.pitch}
      data-zoom={view.zoom}
      data-detail={view.detail}
      onPointerDown={(e) => {
        if (e.button !== 0 || pointers.current.size >= 2) return;
        const start = begin();
        if (!start) return;
        if (!pointers.current.size) gestureStart.current = start;
        e.currentTarget.setPointerCapture(e.pointerId);
        pointers.current.set(e.pointerId, { x: e.clientX, y: e.clientY });
      }}
      onPointerMove={(e) => {
        const points = pointers.current;
        const from = points.get(e.pointerId);
        if (!from) return;
        const to = { x: e.clientX, y: e.clientY };
        const dx = to.x - from.x,
          dy = to.y - from.y;
        if (!dx && !dy) return;
        const other = [...points.values()].find((p) => p !== from);
        points.set(e.pointerId, to);
        const rect = (
          stage ? e.currentTarget.parentElement! : e.currentTarget
        ).getBoundingClientRect();
        if (!rect.width || !rect.height) return;
        const prev = current.current;
        const resize = prev.detail === undefined ? zoomView : detailView;
        const scale = prev.detail ?? prev.zoom;
        if (other) {
          const distance = (p: Point) =>
            Math.max(1, Math.hypot(p.x - other.x, p.y - other.y));
          change(
            resize(
              prev,
              (scale * distance(to)) / distance(from),
              {
                x: ((from.x + other.x) / 2 - rect.left) / rect.width - 0.5,
                y: ((from.y + other.y) / 2 - rect.top) / rect.height - 0.5,
              },
              { x: dx / (2 * rect.width), y: dy / (2 * rect.height) },
            ),
          );
        } else if (
          prev.detail !== undefined ||
          (!stage && e.shiftKey && prev.zoom > 1)
        ) {
          change(
            resize(prev, scale, undefined, {
              x: dx / rect.width,
              y: dy / rect.height,
            }),
          );
        } else {
          change(
            rotateView(prev, (dx * 240) / rect.width, (dy * 120) / rect.height),
          );
        }
      }}
      onLostPointerCapture={release}
      onPointerCancel={release}
      onPointerUp={release}
      onBlur={() => {
        keyStart.current = undefined;
      }}
      onKeyUp={(e) => {
        if (
          !keyStart.current ||
          !["ArrowLeft", "ArrowRight", "=", "+", "-"].includes(e.key)
        )
          return;
        if (canvas.current?.dataset.ready)
          reportGesture(keyStart.current, current.current, onReaction);
        keyStart.current = undefined;
      }}
      onKeyDown={(e) => {
        if (e.altKey || e.ctrlKey || e.metaKey) return;
        if (
          ![
            "Home",
            "ArrowLeft",
            "ArrowRight",
            "ArrowUp",
            "ArrowDown",
            "=",
            "+",
            "-",
          ].includes(e.key)
        )
          return;
        const prev = begin();
        if (!prev) return;
        // 길게 눌러 여러 각도를 지나가도 키를 놓은 방향만 센다.
        if (["ArrowLeft", "ArrowRight", "=", "+", "-"].includes(e.key))
          keyStart.current ??= prev;
        if (prev.detail !== undefined && e.key !== "Home") {
          const x =
            e.key === "ArrowLeft" ? 0.1 : e.key === "ArrowRight" ? -0.1 : 0;
          const y =
            e.key === "ArrowUp" ? 0.1 : e.key === "ArrowDown" ? -0.1 : 0;
          const by = e.key === "-" ? -0.25 : x || y ? 0 : 0.25;
          change(detailView(prev, prev.detail + by, undefined, { x, y }));
          e.preventDefault();
          return;
        }
        switch (e.key) {
          case "Home":
            keyStart.current = undefined;
            change(initialView(0));
            break;
          case "ArrowLeft":
            change(rotateView(prev, -10, 0));
            break;
          case "ArrowRight":
            change(rotateView(prev, 10, 0));
            break;
          case "ArrowUp":
            change(rotateView(prev, 0, 5));
            break;
          case "ArrowDown":
            change(rotateView(prev, 0, -5));
            break;
          case "=":
          case "+":
            change(zoomView(prev, prev.zoom + 0.25));
            break;
          case "-":
            change(zoomView(prev, prev.zoom - 0.25));
            break;
          default:
            return;
        }
        e.preventDefault();
      }}
    />
  );
}
