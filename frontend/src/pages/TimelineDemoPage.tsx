import { memo, useCallback, useRef, useState } from "react";
import { TimelineChapters } from "../broadcast/TimelineChapters";
import { demoPalette } from "../broadcast/demoPalette";
import { SignalRings } from "../broadcast/SignalRings";
import presenter from "../broadcast/presenter.webp";
import {
  demoDuration,
  demoProducts,
  demoVideo,
  replayAt,
  type DemoProduct,
  type Scene,
} from "../broadcast/demoTimeline";
import {
  SHEET,
  SHEET_BODY,
  SHEET_SCROLL,
  SheetHeader,
} from "../products/SheetHeader";
import { elapsed, won } from "../ui/format";
import { PlayIcon, ProductsIcon } from "../ui/icons";
import { Button, Notice } from "../ui/parts";
import "./replay.css";

export function TimelineDemoPage() {
  const video = useRef<HTMLVideoElement>(null);
  const [status, setStatus] = useState<"loading" | "ready" | "failed">(
    "loading",
  );
  const [blocked, setBlocked] = useState(false);
  const [time, setTime] = useState(0);
  const [picked, setPicked] = useState<Scene>();
  const ready = status === "ready";
  const { active, next, cover } = ready
    ? replayAt(time, picked)
    : { active: undefined, next: undefined, cover: demoProducts[0] };

  function updateTime(seconds: number) {
    setTime(seconds);
    if (picked && (seconds < picked.seek || seconds >= picked.at))
      setPicked(undefined);
  }

  const pick = useCallback(
    (scene: Scene) => {
      const el = video.current;
      if (!el || !ready) return;
      setPicked(scene);
      setTime(scene.seek);
      el.currentTime = scene.seek;
      void el.play().catch((error) => {
        if (error.name !== "AbortError" && video.current === el && el.paused)
          setBlocked(true);
      });
    },
    [ready],
  );

  return (
    <div className="replay-layout mx-auto flex h-full max-w-[1540px] flex-col pb-[env(safe-area-inset-bottom)] max-sm:landscape:grid max-sm:landscape:grid-cols-2 wide:grid wide:grid-cols-[minmax(0,1fr)_min(42vw,416px)] wide:gap-4 wide:p-4">
      <section
        data-palette={demoPalette(cover)}
        className="flex min-h-0 min-w-0 flex-[1.35] flex-col wide:gap-3"
        aria-label="녹화 방송"
      >
        <div className="replay-stage relative isolate flex min-h-0 flex-1 items-center overflow-clip wide:rounded-2xl">
          <SignalRings className="pointer-events-none absolute -bottom-[80%] -left-[28%] -z-10 h-[170%] text-white" />
          <div className="replay-copy grid h-full min-w-0 flex-1">
            <div className="replay-mode flex flex-wrap items-center gap-x-3 gap-y-1 font-semibold">
              <span className="replay-badge inline-flex items-center gap-1 rounded-lg bg-white/95 px-2 py-1 font-extrabold photo-label">
                <PlayIcon className="size-3" />
                시연용 다시보기
              </span>
              <span>실제 결제 없음</span>
            </div>
            <div className="replay-title">
              <h1 className="font-black break-keep">{cover.name}</h1>
              <p className="mt-2 font-bold photo-label">원주허브이야기</p>
            </div>
            <img
              src={presenter}
              alt=""
              className="replay-host pointer-events-none"
              width="464"
              height="464"
            />
            <div className="replay-counter">
              <span
                className="flex items-baseline gap-1 font-bold tabular-nums"
                role="timer"
                aria-label="현재 재생 시간과 전체 길이"
              >
                <b className="font-extrabold photo-label">
                  {elapsed(time * 1000)}
                </b>
                <span aria-hidden="true">/</span>
                {elapsed(demoDuration * 1000)}
              </span>
              <progress
                className="mt-1 block w-full"
                aria-label="녹화 방송 재생 위치"
                value={Math.min(time, demoDuration)}
                max={demoDuration}
              />
            </div>
          </div>
          {status === "failed" ? (
            <div className="replay-error flex h-full w-1/2 items-center justify-center bg-white/90">
              <Notice
                onRetry={() => {
                  setTime(0);
                  setPicked(undefined);
                  setBlocked(false);
                  setStatus("loading");
                }}
              >
                영상을 재생할 수 없어요.
              </Notice>
            </div>
          ) : (
            <div className="replay-portrait relative">
              <video
                ref={video}
                controls
                playsInline
                preload="metadata"
                className="absolute inset-0 size-full object-contain"
                aria-label="아침연한 생활세트 다시보기"
                src={demoVideo}
                poster={demoProducts[0].image}
                onLoadedMetadata={(e) =>
                  setStatus(
                    Math.abs(e.currentTarget.duration - demoDuration) < 1
                      ? "ready"
                      : "failed",
                  )
                }
                onError={() => setStatus("failed")}
                onPlay={() => setBlocked(false)}
                onTimeUpdate={(e) => updateTime(e.currentTarget.currentTime)}
                onSeeked={(e) => updateTime(e.currentTarget.currentTime)}
              />
              {blocked && (
                <span
                  role="status"
                  className="pointer-events-none absolute inset-x-2 top-1/2 -translate-y-1/2 rounded-lg bg-white/95 px-3 py-2 text-center text-body-14 font-bold break-keep"
                >
                  영상의 재생 버튼을 눌러 주세요.
                </span>
              )}
            </div>
          )}
        </div>
        <DemoBuyBar
          active={active}
          next={next}
          onPick={pick}
          hint={
            status === "failed"
              ? "영상이 열리면 장면을 선택할 수 있어요."
              : ready
                ? "목차에서 시간을 누르면 해당 장면을 다시 볼 수 있어요."
                : "영상을 불러오는 중이에요."
          }
        />
      </section>
      <TimelineChapters active={active} ready={ready} onPick={pick} />
    </div>
  );
}

const DemoBuyBar = memo(function DemoBuyBar({
  active,
  hint,
  next,
  onPick,
}: {
  active?: Scene;
  hint: string;
  next?: Scene;
  onPick: (scene: Scene) => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  // 다른 설명으로 넘어가도 창을 열 때 고른 상품과 가격을 유지한다.
  const [selected, setSelected] = useState<DemoProduct>();
  const close = () => dialog.current?.close();
  const preview = active ?? next;
  return (
    <>
      <div className="photo-facts flex h-20 shrink-0 items-center gap-3 border-y border-gray-200 px-3 md:px-4 wide:rounded-xl wide:border">
        {preview && (
          <img
            src={preview.product.image}
            alt=""
            className="size-14 rounded-xl object-cover max-[360px]:hidden max-md:landscape:hidden"
          />
        )}
        {active ? (
          <>
            <div role="status" className="min-w-0">
              <p className="truncate text-caption-12 font-bold photo-label">
                지금 소개 중 · {active.topic}
              </p>
              <p className="truncate text-body-14 font-bold md:text-title-16">
                {active.product.name}
              </p>
              <b className="text-title-16 font-extrabold tabular-nums md:text-heading-20">
                {won(active.product.price)}
              </b>
            </div>
            <Button
              className="ml-auto min-h-12 shrink-0 max-sm:px-3 md:min-h-14"
              aria-haspopup="dialog"
              aria-label={`${active.product.name} 모의 구매`}
              onClick={() => {
                setSelected(active.product);
                dialog.current?.showModal();
              }}
            >
              모의 구매
            </Button>
          </>
        ) : next ? (
          <>
            <div role="status" className="min-w-0">
              <p className="text-caption-13 font-bold text-brand-600 tabular-nums">
                다음 장면 ·{" "}
                {elapsed(Math.round(next.at * 1000)).padStart(5, "0")}
              </p>
              <p className="text-body-14 font-extrabold break-keep md:text-title-16">
                {next.product.name} · {next.topic}
              </p>
            </div>
            <Button
              tone="plain"
              className="ml-auto shrink-0 gap-1.5 px-3! text-brand-600!"
              aria-label={`다음 설명 ${next.product.name} ${next.topic} 재생`}
              onClick={() => onPick(next)}
            >
              <PlayIcon className="size-4" />
              다음 설명
            </Button>
          </>
        ) : (
          <>
            <ProductsIcon className="size-6 text-brand-600 max-sm:hidden" />
            <p
              role="status"
              className="min-w-0 text-body-14 font-semibold break-keep"
            >
              {hint}
            </p>
          </>
        )}
      </div>
      <dialog
        ref={dialog}
        data-palette={demoPalette(selected)}
        aria-labelledby="demo-purchase-title"
        aria-describedby="demo-guide"
        onClick={({ currentTarget, target }) => {
          if (target === currentTarget) close();
        }}
        className={`${SHEET} md:max-w-120`}
      >
        <div className={SHEET_BODY}>
          <SheetHeader
            id="demo-purchase-title"
            title="모의 구매"
            onClose={close}
          />
          <div className={SHEET_SCROLL}>
            {selected && (
              <div className="flex items-center gap-4 md:gap-6">
                <img
                  src={selected.image}
                  alt=""
                  className="w-20 shrink-0 rounded-xl md:w-28"
                />
                <div>
                  <p className="text-body-14 font-bold photo-label">
                    원주허브이야기
                  </p>
                  <p className="mt-1 text-title-16 font-bold break-keep md:text-heading-20">
                    {selected.name}
                  </p>
                  <b className="mt-2 block text-heading-24 font-extrabold tabular-nums md:text-heading-28">
                    {won(selected.price)}
                  </b>
                </div>
              </div>
            )}
            <p
              id="demo-guide"
              className="photo-facts mt-4 rounded-xl px-4 py-3 text-body-14 font-semibold break-keep"
            >
              체험용 가격이에요. 실제 주문이나 결제는 진행되지 않아요.
            </p>
          </div>
          <div className="px-4 pt-1 md:px-6">
            <Button className="min-h-12 w-full md:min-h-14" onClick={close}>
              모의 구매 확인 닫기
            </Button>
          </div>
        </div>
      </dialog>
    </>
  );
});
