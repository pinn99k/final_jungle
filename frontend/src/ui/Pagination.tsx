import type { RefObject } from "react";
import type { PageTrail } from "./usePageTrail";
import { NextIcon } from "./icons";
import { FOCUS } from "./parts";

type Props = {
  label: string;
  trail: PageTrail;
  next: number | null | undefined;
  start: RefObject<HTMLElement | null>;
  onMove?: () => void;
};

export function Pagination({ label, trail, next, start, onMove }: Props) {
  const { index, cursors } = trail;
  const forward = next != null && !cursors.slice(0, index + 1).includes(next);
  const last =
    forward && cursors[index + 1] === next ? cursors.length - 1 : index;
  if (index === 0 && !forward) return null;

  function go(target: number) {
    if (target === index) return;
    onMove?.();
    trail.move(target, next);
    start.current?.focus({ preventScroll: true });
    start.current?.scrollIntoView({ block: "start" });
  }

  const first = Math.max(0, Math.min(index - 1, last - 2));
  const button = `inline-flex min-h-11 min-w-11 items-center justify-center rounded-xl text-body-14 font-bold tabular-nums hover:bg-gray-100 disabled:bg-gray-100 disabled:text-gray-500 disabled:cursor-not-allowed disabled:hover:bg-gray-100 aria-[current=page]:bg-action aria-[current=page]:text-action-ink ${FOCUS}`;
  return (
    <nav
      aria-label={label + " 페이지"}
      className="sticky bottom-0 z-10 flex flex-wrap items-center justify-center gap-1 border-t border-gray-200 bg-white py-2 sm:gap-2"
    >
      <button
        type="button"
        className={button + " px-2"}
        disabled={index === 0}
        onClick={() => go(index - 1)}
      >
        <NextIcon className="size-4 rotate-180" />
        이전
      </button>
      {first > 0 && (
        <>
          <button
            className={button}
            type="button"
            onClick={() => go(0)}
            aria-label="1페이지"
          >
            1
          </button>
          {first > 1 && (
            <span aria-hidden className="text-gray-500">
              …
            </span>
          )}
        </>
      )}
      {Array.from({ length: Math.min(3, last + 1) }, (_, offset) => {
        const page = first + offset;
        return (
          <button
            key={page}
            className={button}
            type="button"
            aria-label={`${page + 1}페이지`}
            aria-current={index === page ? "page" : undefined}
            onClick={() => go(page)}
          >
            {page + 1}
          </button>
        );
      })}
      <button
        type="button"
        className={button + " px-2"}
        disabled={!forward}
        onClick={() => go(index + 1)}
      >
        다음
        <NextIcon className="size-4" />
      </button>
    </nav>
  );
}
