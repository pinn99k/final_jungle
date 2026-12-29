import { useLayoutEffect, useRef, useState } from "react";
import { CloseIcon, NextIcon, PrevIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import "./photoViewer.css";

/** 같은 사진을 크게 보거나 앞뒤로 넘긴다. 닫으면 마지막으로 본 사진으로 돌아간다. */
export function PhotoViewer({
  name,
  urls,
  initial,
  onFinish,
}: {
  name: string;
  urls: string[];
  initial: number;
  onFinish: (index: number) => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const touch = useRef<{ x: number; y: number } | null>(null);
  const [index, setIndex] = useState(initial);
  const [zoom, setZoom] = useState(false);
  const viewport = useRef<HTMLDivElement>(null);
  const zoomPoint = useRef({ x: 0.5, y: 0.5 });
  useLayoutEffect(() => {
    const pane = viewport.current;
    if (!pane) return;
    const { x, y } = zoomPoint.current;
    pane.scrollTo(
      zoom ? (2 * x - 0.5) * pane.clientWidth : 0,
      zoom ? (2 * y - 0.5) * pane.clientHeight : 0,
    );
  }, [zoom]);
  const move = (by: number) => {
    setZoom(false);
    setIndex((i) => (i + by + urls.length) % urls.length);
  };

  useLayoutEffect(() => {
    const el = dialog.current;
    el?.showModal();
    return () => el?.close();
  }, []);

  return (
    <dialog
      ref={dialog}
      aria-label="상품 사진 크게 보기"
      className="photo-viewer m-auto overflow-hidden rounded-2xl bg-white text-gray-900 shadow-float backdrop:bg-gray-900/45"
      onClose={({ currentTarget }) => {
        if (!currentTarget.open) onFinish(index);
      }}
      onClick={({ currentTarget, target }) => {
        if (target === currentTarget) currentTarget.close();
      }}
      onKeyDown={(event) => {
        if (
          zoom ||
          urls.length < 2 ||
          event.altKey ||
          event.ctrlKey ||
          event.metaKey
        )
          return;
        if (event.key === "ArrowLeft" || event.key === "ArrowRight") {
          event.preventDefault();
          move(event.key === "ArrowLeft" ? -1 : 1);
        }
      }}
    >
      <div className="flex items-center gap-3 px-3 pl-4 py-1.5">
        <h2 className="flex-1 truncate text-title-16 font-extrabold">{name}</h2>
        <button
          type="button"
          className={`grid size-11 shrink-0 place-items-center rounded-full hover:bg-gray-100 ${FOCUS}`}
          onClick={() => dialog.current?.close()}
          aria-label="큰 사진 닫기"
        >
          <CloseIcon />
        </button>
      </div>
      <div
        ref={viewport}
        className={`photo-viewport overscroll-contain ${zoom ? "overflow-auto" : "overflow-hidden"}`}
        onTouchStart={({ touches }) => {
          touch.current =
            !zoom && touches.length === 1
              ? { x: touches[0].clientX, y: touches[0].clientY }
              : null;
        }}
        onTouchCancel={() => {
          touch.current = null;
        }}
        onTouchEnd={({ changedTouches }) => {
          if (!touch.current || urls.length < 2) return;
          const dx = changedTouches[0].clientX - touch.current.x;
          const dy = changedTouches[0].clientY - touch.current.y;
          touch.current = null;
          if (Math.abs(dx) > Math.max(40, Math.abs(dy) * 1.5))
            move(dx < 0 ? 1 : -1);
        }}
      >
        <button
          type="button"
          className={`block focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-brand-600 ${zoom ? "size-[200%] cursor-zoom-out!" : "size-full cursor-zoom-in!"}`}
          aria-label={zoom ? "원래 크기로 보기" : "사진 두 배로 확대"}
          onClick={({ clientX, clientY, detail }) => {
            const pane = viewport.current;
            if (pane && !zoom) {
              const rect = pane.getBoundingClientRect();
              const fx = detail ? (clientX - rect.left) / rect.width : 0.5;
              const fy = detail ? (clientY - rect.top) / rect.height : 0.5;
              zoomPoint.current = { x: fx, y: fy };
            }
            setZoom(!zoom);
          }}
        >
          <img
            key={urls[index]}
            src={urls[index]}
            alt={`${name} 사진 ${index + 1}`}
            draggable="false"
            className="size-full object-contain"
          />
        </button>
      </div>
      <div className="flex items-center justify-between gap-3 border-t border-gray-200 px-3 py-2">
        <button
          type="button"
          className={`min-h-11 rounded-full bg-brand-50 px-4 text-body-14 font-bold text-brand-600 hover:bg-brand-400/35 ${FOCUS}`}
          onClick={() => {
            zoomPoint.current = { x: 0.5, y: 0.5 };
            setZoom(!zoom);
          }}
        >
          {zoom ? "원래 크기" : "2배 확대"}
        </button>
        {urls.length > 1 && (
          <div className="flex items-center gap-2">
            <button
              type="button"
              aria-label="이전 사진"
              className={`grid size-11 place-items-center rounded-full hover:bg-gray-100 ${FOCUS}`}
              onClick={() => move(-1)}
            >
              <PrevIcon className="size-5" />
            </button>
            <span
              aria-live="polite"
              aria-atomic="true"
              className="text-body-14 font-bold tabular-nums"
            >
              {index + 1} / {urls.length}
            </span>
            <button
              type="button"
              aria-label="다음 사진"
              className={`grid size-11 place-items-center rounded-full hover:bg-gray-100 ${FOCUS}`}
              onClick={() => move(1)}
            >
              <NextIcon className="size-5" />
            </button>
          </div>
        )}
      </div>
    </dialog>
  );
}
