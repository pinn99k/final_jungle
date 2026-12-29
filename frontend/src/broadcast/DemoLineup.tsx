import { useEffect, useRef, useState } from "react";
import { Link } from "react-router";
import { won } from "../ui/format";
import { NextIcon, PlayIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import { demoChannels, previewVideo } from "./demoChannels";
import { demoPalette } from "./demoPalette";
import { LIVE_HEIGHT } from "./liveHeight";
import "./demoLineup.css";

export function OnAirBars({ moving = true }: { moving?: boolean }) {
  return (
    <span aria-hidden className="demo-bars" data-moving={moving}>
      <i />
      <i />
      <i />
      <i />
    </span>
  );
}

/** 홈에는 짧은 무음 예고편만 쓴다. 실험실에서는 정지 사진만 받아 시연 본편을 미리 내려받지 않는다. */
export function DemoLineup({
  preview = false,
  featured = false,
}: {
  preview?: boolean;
  featured?: boolean;
}) {
  const row = useRef<HTMLUListElement>(null);
  const [paused, setPaused] = useState(
    () => !preview || matchMedia("(prefers-reduced-motion: reduce)").matches,
  );
  useEffect(() => {
    const el = row.current;
    if (!el || !preview) return;
    const videos = el.querySelectorAll("video");
    const visible = new Set<Element>();
    const sync = () => {
      for (const video of videos) {
        if (paused || document.hidden || video.hidden || !visible.has(video))
          video.pause();
        else if (video.paused)
          void video.play().catch((error) => {
            if (!video.isConnected || error.name === "AbortError") return;
            if (error.name === "NotAllowedError") setPaused(true);
            else video.hidden = true;
          });
      }
    };
    const observer =
      typeof IntersectionObserver === "undefined"
        ? null
        : new IntersectionObserver((entries) => {
            for (const entry of entries) {
              if (entry.isIntersecting) visible.add(entry.target);
              else visible.delete(entry.target);
            }
            sync();
          });
    videos.forEach((video) => {
      if (observer) observer.observe(video);
      else visible.add(video);
    });
    document.addEventListener("visibilitychange", sync);
    sync();
    return () => {
      observer?.disconnect();
      document.removeEventListener("visibilitychange", sync);
      videos.forEach((video) => video.pause());
    };
  }, [preview, paused]);

  function nextPreview() {
    const el = row.current;
    if (!el || el.children.length < 2) return;
    const step =
      el.children[1].getBoundingClientRect().left -
      el.children[0].getBoundingClientRect().left;
    const end = el.scrollLeft + el.clientWidth >= el.scrollWidth - 1;
    el.scrollTo({
      left: end ? 0 : el.scrollLeft + step,
      behavior: matchMedia("(prefers-reduced-motion: reduce)").matches
        ? "instant"
        : "smooth",
    });
  }

  return (
    <section
      aria-labelledby="demo-lineup"
      className={featured ? "demo-feature" : "mt-3 sm:mt-5 md:mt-7"}
    >
      <div className="mb-1 sm:mb-2 flex min-h-11 items-center gap-2">
        <h2
          id="demo-lineup"
          className="flex items-center gap-2 text-heading-20 font-extrabold md:text-heading-24"
        >
          <span className="text-signal">
            <OnAirBars moving={!paused} />
          </span>
          {featured ? "살구 라이브" : "모의 방송"}{" "}
          <span className="text-signal">{demoChannels.length}</span>
        </h2>
        <span className="hidden text-body-14 font-medium text-gray-500 sm:inline">
          녹화 영상으로 진행해요
        </span>
        {preview && (
          <button
            type="button"
            onClick={() => setPaused(!paused)}
            className={`ml-auto flex min-h-11 items-center gap-1.5 rounded-lg px-1 text-caption-13 font-bold text-gray-500 hover:text-brand-600 ${FOCUS}`}
          >
            {paused ? (
              <PlayIcon className="size-4" />
            ) : (
              <span aria-hidden className="mx-1 h-3 w-2 border-x-[3px]" />
            )}
            미리보기 {paused ? "재생" : "멈춤"}
          </button>
        )}
      </div>
      <div className="relative">
        {featured && demoChannels.length > 1 && (
          <button
            type="button"
            aria-label="다음 모의 방송 미리보기"
            onClick={nextPreview}
            className={`absolute right-1 top-1/2 z-10 grid size-11 -translate-y-1/2 place-items-center rounded-full bg-white/95 text-gray-900 shadow-sm sm:hidden ${FOCUS}`}
          >
            <NextIcon className="size-5" />
          </button>
        )}
        <ul
          ref={row}
          className={`demo-list grid grid-cols-3 gap-2 sm:gap-3 lg:gap-4 ${featured ? LIVE_HEIGHT : "demo-row-height"}`}
        >
          {demoChannels.map((channel) => {
            const { id, product, headline, name } = channel;
            return (
              <li
                key={id}
                data-palette={demoPalette(product)}
                className="min-w-0"
              >
                <Link
                  to={`/demo/live/${id}`}
                  aria-label={`${product.name} ${won(product.price)} 모의 방송 보기`}
                  className={`demo-tile group relative isolate flex h-full flex-col overflow-hidden rounded-xl photo-panel sm:flex-row md:rounded-2xl ${FOCUS}`}
                >
                  <span className="demo-still relative block shrink-0 overflow-hidden">
                    <img
                      src={product.image}
                      className="absolute inset-0 size-full object-cover"
                      alt=""
                    />
                    {preview && (
                      <video
                        aria-hidden
                        muted
                        loop
                        playsInline
                        preload="none"
                        disablePictureInPicture
                        tabIndex={-1}
                        src={previewVideo(channel)}
                        poster={product.image}
                        onError={({ currentTarget }) => {
                          currentTarget.hidden = true;
                        }}
                        className="pointer-events-none absolute inset-0 size-full object-cover"
                      />
                    )}
                    <span className="demo-mark absolute bottom-2 left-2 grid size-6 place-items-center rounded-full bg-white/95 photo-label shadow-sm">
                      <PlayIcon className="size-3.5" />
                    </span>
                  </span>
                  {featured ? (
                    <>
                      <span className="absolute top-3 left-3 flex items-center gap-1 rounded-md bg-signal px-2 py-1 text-caption-12 font-extrabold text-white md:top-4 md:left-4">
                        <OnAirBars moving={!paused} />
                        모의 방송
                      </span>
                      <span className="demo-caption absolute inset-x-0 bottom-0 flex items-end gap-1 p-4 text-white lg:p-5">
                        <span className="flex min-w-0 flex-1 flex-col">
                          <span className="truncate text-caption-13 font-bold lg:text-body-14">
                            {headline}
                          </span>
                          <b className="mt-1 truncate text-heading-20 font-extrabold sm:max-md:text-title-16 lg:text-heading-24">
                            {product.name}
                          </b>
                          <b className="mt-1 text-title-16 font-extrabold tabular-nums lg:text-heading-20">
                            {won(product.price)}
                          </b>
                        </span>
                        <span className="grid size-11 shrink-0 place-items-center rounded-full bg-white text-action motion-safe:transition-transform motion-safe:group-hover:scale-110 sm:max-md:hidden">
                          <PlayIcon className="size-6" />
                        </span>
                      </span>
                    </>
                  ) : (
                    <span className="relative flex min-w-0 flex-1 flex-col justify-center px-2 py-2.5 sm:px-3 lg:px-5 lg:py-4">
                      <span className="hidden truncate text-caption-13 font-bold photo-label sm:block lg:text-body-14">
                        {headline}
                      </span>
                      <b className="flex items-center justify-between text-body-15 font-extrabold group-hover:underline underline-offset-4 sm:mt-1 sm:text-title-16 lg:text-heading-20">
                        <span>
                          <span className="max-lg:hidden">아침연한 </span>
                          {name}
                        </span>
                        <NextIcon className="size-3.5 photo-label max-[350px]:hidden sm:max-lg:hidden lg:size-4" />
                      </b>
                      <span className="mt-0.5 text-caption-13 font-bold tabular-nums sm:text-body-14 lg:mt-2 lg:text-title-16">
                        {won(product.price)}
                      </span>
                    </span>
                  )}
                </Link>
              </li>
            );
          })}
        </ul>
      </div>
    </section>
  );
}
