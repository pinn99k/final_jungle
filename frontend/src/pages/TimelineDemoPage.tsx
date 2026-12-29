import { useRef, useState } from "react";
import { TimelineChapters } from "../broadcast/TimelineChapters";
import {
  demoDuration,
  demoProducts,
  demoVideo,
  sceneAt,
  type DemoProduct,
  type Scene,
} from "../broadcast/demoTimeline";
import { elapsed, won } from "../ui/format";
import { CloseIcon, ProductsIcon } from "../ui/icons";
import { Button, FOCUS, Notice } from "../ui/parts";

export function TimelineDemoPage() {
  const video = useRef<HTMLVideoElement>(null);
  const [status, setStatus] = useState<"loading" | "ready" | "failed">(
    "loading",
  );
  const [blocked, setBlocked] = useState(false);
  const [time, setTime] = useState(0);
  const [picked, setPicked] = useState<Scene>();
  const ready = status === "ready";
  const active = ready ? sceneAt(time, picked) : undefined;
  function updateTime(seconds: number) {
    setTime(seconds);
    if (picked && (seconds < picked.seek || seconds >= picked.at))
      setPicked(undefined);
  }
  function pick(scene: Scene) {
    const el = video.current;
    if (!el || !ready) return;
    setPicked(scene);
    setTime(scene.seek);
    el.currentTime = scene.seek;
    void el.play().catch((error) => {
      if (error.name !== "AbortError" && video.current === el && el.paused)
        setBlocked(true);
    });
  }
  return (
    <div className="mx-auto flex h-full max-w-[1540px] flex-col pb-[env(safe-area-inset-bottom)] max-sm:landscape:grid max-sm:landscape:grid-cols-2 wide:grid wide:grid-cols-[minmax(0,1fr)_min(42vw,416px)] wide:gap-4 wide:p-4">
      <section
        className="flex min-h-0 min-w-0 flex-[1.35] flex-col wide:gap-3"
        aria-label="녹화 방송"
      >
        <div className="relative flex min-h-0 flex-1 items-center justify-center overflow-hidden bg-black wide:rounded-xl">
          {status === "failed" ? (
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
          ) : (
            <>
              <video
                ref={video}
                controls
                playsInline
                preload="metadata"
                className="absolute inset-0 h-full w-full object-contain"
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
              <span className="pointer-events-none absolute top-3 left-3 rounded bg-gray-900/80 px-2 py-1 text-caption-12 font-bold">
                다시보기 · 시연용
              </span>
              {blocked && (
                <span
                  role="status"
                  className="pointer-events-none absolute rounded-lg bg-black/80 px-4 py-2 text-body-14"
                >
                  영상의 재생 버튼을 눌러 주세요.
                </span>
              )}
            </>
          )}
        </div>
        <DemoBuyBar
          active={active}
          hint={
            status === "failed"
              ? "영상이 열리면 장면을 선택할 수 있어요."
              : ready
                ? "목차에서 시간을 누르면 해당 상품 설명이 재생돼요."
                : "영상을 불러오는 중이에요."
          }
        />
        <div className="px-4 py-2 wide:px-1 [@media(max-height:665px)]:sr-only">
          <h1 className="truncate text-title-16 font-bold lg:text-heading-24">
            아침연한 생활세트
          </h1>
          <p className="text-caption-13 text-dark-muted">
            원주허브이야기 · {elapsed(demoDuration * 1000)} · 실제 결제 없음
          </p>
        </div>
      </section>
      <TimelineChapters active={active} ready={ready} onPick={pick} />
    </div>
  );
}

function DemoBuyBar({ active, hint }: { active?: Scene; hint: string }) {
  const dialog = useRef<HTMLDialogElement>(null);
  // 창이 열린 뒤 다음 설명으로 넘어가도 처음 누른 상품과 가격을 유지한다.
  const [selected, setSelected] = useState<DemoProduct>();
  return (
    <>
      <div className="flex h-20 shrink-0 items-center gap-3 bg-dark-panel px-4 wide:rounded-xl">
        {active ? (
          <>
            <img
              src={active.product.image}
              alt=""
              className="size-14 rounded-lg object-cover max-[360px]:hidden max-md:landscape:hidden"
            />
            <div role="status" className="min-w-0">
              <p className="truncate text-caption-13 font-bold text-brand-400">
                지금 소개 중 · {active.topic}
              </p>
              <p className="truncate text-body-15">{active.product.name}</p>
              <b className="text-body-15">{won(active.product.price)}</b>
            </div>
            <Button
              className="ml-auto min-h-14 shrink-0"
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
        ) : (
          <>
            <ProductsIcon className="size-6 text-brand-400" />
            <p role="status" className="text-body-14 break-keep">
              {hint}
            </p>
          </>
        )}
      </div>
      <dialog
        ref={dialog}
        aria-labelledby="demo-purchase-title"
        className="m-auto max-h-[85dvh] w-full overflow-y-auto rounded-xl border border-dark-line bg-dark-panel p-5 text-dark-text backdrop:bg-black/70 narrow:mb-0 narrow:max-h-[66dvh] narrow:rounded-b-none wide:max-w-md"
      >
        <div className="flex items-center justify-between">
          <h2 id="demo-purchase-title" className="text-heading-20 font-bold">
            모의 구매
          </h2>
          <button
            type="button"
            className={`grid size-11 place-items-center ${FOCUS}`}
            aria-label="닫기"
            onClick={() => dialog.current?.close()}
          >
            <CloseIcon />
          </button>
        </div>
        {selected && (
          <div className="my-4 flex items-center gap-4 border-y border-dark-line py-4">
            <img
              src={selected.image}
              alt=""
              className="size-20 rounded-lg object-cover"
            />
            <div>
              <p className="text-body-14 text-dark-muted">원주허브이야기</p>
              <p className="text-title-16">{selected.name}</p>
              <b className="text-heading-20">{won(selected.price)}</b>
            </div>
          </div>
        )}
        <p className="text-body-15 break-keep">
          체험용 가격이에요. 실제 주문이나 결제는 진행되지 않아요.
        </p>
        <Button
          className="mt-5 min-h-14 w-full"
          onClick={() => dialog.current?.close()}
        >
          모의 구매 확인 닫기
        </Button>
      </dialog>
    </>
  );
}
