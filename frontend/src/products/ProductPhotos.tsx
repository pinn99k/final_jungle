import { type SyntheticEvent, useRef, useState } from "react";
import { PhotoViewer } from "./PhotoViewer";
import { NextIcon, PrevIcon, SearchIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";

type Props = {
  name: string;
  urls: string[];
  compact?: boolean;
  onPhoto?: (event: SyntheticEvent<HTMLImageElement>) => void;
};

/** 상품 상세와 방송 안의 사진첩. 화면을 쓸어 넘기거나 작은 사진을 골라서 본다. */
export function ProductPhotos({ name, urls, compact = false, onPhoto }: Props) {
  const strip = useRef<HTMLDivElement>(null);
  const [shown, setShown] = useState(0);
  const [large, setLarge] = useState<number>();
  const many = urls.length > 1;

  const show = (index: number, instant = false) => {
    const still = matchMedia("(prefers-reduced-motion: reduce)").matches;
    strip.current?.scrollTo({
      left: strip.current.clientWidth * ((index + urls.length) % urls.length),
      behavior: still || instant ? "auto" : "smooth",
    });
  };

  return (
    <div
      className={
        compact ? "min-w-0 max-md:contents" : "-mx-4 -mt-4 min-w-0 md:m-0"
      }
    >
      <div className="relative min-w-0">
        <div
          ref={strip}
          onScroll={({ currentTarget: { scrollLeft, clientWidth } }) => {
            if (clientWidth)
              setShown(
                Math.min(
                  urls.length - 1,
                  Math.max(0, Math.round(scrollLeft / clientWidth)),
                ),
              );
          }}
          role={many ? "group" : undefined}
          aria-label={many ? `상품 사진 ${urls.length}장` : undefined}
          onKeyDown={(event) => {
            if (!many || event.altKey || event.ctrlKey || event.metaKey) return;
            if (event.key === "ArrowLeft" || event.key === "ArrowRight") {
              event.preventDefault();
              const next =
                (shown + (event.key === "ArrowLeft" ? -1 : 1) + urls.length) %
                urls.length;
              show(next);
              strip.current
                ?.querySelectorAll("button")
                [next]?.focus({ preventScroll: true });
            }
          }}
          className={`flex snap-x snap-mandatory [scrollbar-width:none] overflow-x-auto overscroll-x-contain bg-gray-50 ${compact ? "rounded-xl" : "md:rounded-xl"} ${FOCUS}`}
        >
          {urls.map((url, index) => (
            <button
              key={url}
              type="button"
              onClick={() => setLarge(index)}
              aria-label={`상품 사진 ${index + 1} 크게 보기`}
              aria-haspopup="dialog"
              tabIndex={index === shown ? 0 : -1}
              className="aspect-square w-full shrink-0 snap-center snap-always cursor-zoom-in! focus-visible:outline-2 focus-visible:-outline-offset-4 focus-visible:outline-brand-600"
            >
              <img
                draggable="false"
                src={url}
                onLoad={index === 0 ? onPhoto : undefined}
                alt={index ? `${name} 사진 ${index + 1}` : name}
                loading={index ? "lazy" : "eager"}
                className="size-full object-contain"
              />
            </button>
          ))}
        </div>
        <span
          aria-hidden="true"
          className={`pointer-events-none absolute inset-0 inset-ring-1 inset-ring-gray-900/5 ${compact ? "rounded-xl" : "md:rounded-xl"}`}
        />
        <span
          aria-hidden="true"
          className={`pointer-events-none absolute grid place-items-center rounded-full bg-white/95 text-gray-900 ring-1 ring-gray-900/10 ${compact ? "bottom-2 left-2 size-6 md:size-8" : "bottom-4 left-4 size-9"}`}
        >
          <SearchIcon className={compact ? "size-4 md:size-5" : "size-5"} />
        </span>
        {many && (
          <>
            {!compact &&
              ([-1, 1] as const).map((by) => (
                <button
                  key={by}
                  type="button"
                  onClick={() => show(shown + by)}
                  aria-label={by === 1 ? "다음 사진" : "이전 사진"}
                  className={`absolute top-1/2 hidden size-11 -translate-y-1/2 place-items-center rounded-full bg-white/95 text-brand-600 ring-1 ring-gray-900/10 hover:bg-brand-50 md:grid pointer-fine:grid ${by === 1 ? "right-3" : "left-3"} ${FOCUS}`}
                >
                  {by === 1 ? (
                    <NextIcon className="size-5" />
                  ) : (
                    <PrevIcon className="size-5" />
                  )}
                </button>
              ))}
            <span
              className={`pointer-events-none absolute rounded-full bg-white/95 font-bold text-brand-600 tabular-nums ring-1 ring-gray-900/5 ${compact ? "right-2 bottom-2 px-2 py-0.5 text-caption-12" : "right-4 bottom-4 px-3 py-1 text-caption-13"}`}
            >
              {shown + 1} / {urls.length}
            </span>
          </>
        )}
      </div>
      {many && (
        <ul
          className={`mt-2 flex gap-2 py-1 ${compact ? "flex-wrap max-md:order-last max-md:col-span-full max-md:mt-0 max-md:py-0" : "flex-wrap px-4 md:px-0"}`}
        >
          {urls.map((url, index) => (
            <li key={url}>
              <button
                type="button"
                aria-label={`사진 ${index + 1} 보기`}
                aria-current={index === shown}
                onClick={() => show(index)}
                className={`block overflow-hidden rounded-lg border border-gray-200 bg-gray-100 motion-safe:transition-colors hover:border-brand-600 aria-current:border-2 aria-current:border-brand-600 aria-current:p-0.5 aria-current:bg-white ${compact ? "size-11 md:size-13" : "size-13 md:size-16 lg:size-18"} ${FOCUS}`}
              >
                <img
                  src={url}
                  alt=""
                  loading="lazy"
                  className="size-full rounded-sm object-cover"
                />
              </button>
            </li>
          ))}
        </ul>
      )}
      {large !== undefined && (
        <PhotoViewer
          name={name}
          urls={urls}
          initial={large}
          onFinish={(index) => {
            setLarge(undefined);
            show(index, true);
            strip.current
              ?.querySelectorAll("button")
              [index]?.focus({ preventScroll: true });
          }}
        />
      )}
    </div>
  );
}
