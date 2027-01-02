import { useEffect, useRef, useState, type ReactNode } from "react";
import { SpeakerIcon, SpeakerMutedIcon } from "../ui/icons";
import { Button } from "../ui/parts";
import { LiveProduct } from "./LiveProduct";
import { localPresentation } from "./localPresentation";
import { LiveStamp } from "./ShowCover";
import type { Live } from "../live/useLive";
import { ViewerCount } from "./ViewerCount";

/** 진행 창과 동시에 열어 둔다. 소리를 두 번 재생하지 않게 시청 창은 무음으로 시작한다. */
export function LocalViewer({
  id,
  live,
  startedAt,
  aiHosted,
  children,
}: {
  id: number;
  live: Live;
  startedAt: string | null;
  aiHosted: boolean;
  children: ReactNode;
}) {
  const [show, setShow] = useState(() => localPresentation(id, window));
  const stream = show?.stream;
  const [muted, setMuted] = useState(true);
  const video = useRef<HTMLVideoElement>(null);

  useEffect(() => {
    const screen = video.current;
    if (!stream || !screen) return;
    let left = false;
    screen.srcObject = stream;
    void screen.play().catch(() => {
      if (!left) setShow(undefined);
    });
    // 창을 닫거나 새로고침하면 원본 트랙에서 종료 이벤트가 오지 않을 수도 있다.
    const timer = window.setInterval(() => {
      if (localPresentation(id, window)?.stream !== stream) setShow(undefined);
    }, 1000);
    return () => {
      left = true;
      clearInterval(timer);
      // 원본 트랙은 진행 창이 관리한다. 시청을 중단해도 방송은 계속된다.
      screen.srcObject = null;
    };
  }, [id, stream]);

  if (!stream) return children;
  return (
    <div className="@container relative bg-brand-900">
      <video
        ref={video}
        aria-label="방송 영상"
        playsInline
        muted={muted}
        className="block aspect-video max-h-[calc(var(--viewer-height)-3.25rem)] w-full object-contain"
      />
      <div className="pointer-events-none absolute top-2 left-2 flex">
        <ViewerCount key={live.listening} live={live} />
      </div>
      <div className="flex h-13 items-center justify-between gap-1 px-2 @2xl:gap-3 @2xl:px-4">
        <LiveStamp startedAt={startedAt} />
        <span
          className={`text-caption-12 font-semibold break-keep text-white ${show.product ? "hidden @3xl:inline" : ""}`}
        >
          이 PC에서만 시연 중
        </span>
        {aiHosted && show.product && <LiveProduct product={show.product} />}
        <Button
          tone="overlay"
          className="shrink-0 gap-2 px-0! min-w-11 @xl:px-3!"
          aria-label={muted ? "소리 켜기" : "소리 끄기"}
          onClick={() => setMuted(!muted)}
        >
          {muted ? (
            <SpeakerMutedIcon className="size-5" />
          ) : (
            <SpeakerIcon className="size-5" />
          )}
          <span className="hidden @xl:inline">
            {muted ? "소리 켜기" : "소리 끄기"}
          </span>
        </Button>
      </div>
    </div>
  );
}
