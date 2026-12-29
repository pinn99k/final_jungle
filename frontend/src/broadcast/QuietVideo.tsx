import { useEffect, useEffectEvent, useRef, useState } from "react";

/** 소리 없는 예고편. 화면에 보이는 동안에만 틀고, 틀지 못하면 뒤에 깔린 사진이 보인다. */
export function QuietVideo({
  src,
  paused,
  setPaused,
  onEnded,
  onFailed,
  className,
}: {
  src: string;
  paused: boolean;
  /** 브라우저가 저절로 트는 것을 막으면 멈춘 것으로 바꾼다. */
  setPaused: (paused: boolean) => void;
  /** 없으면 처음부터 되풀이한다. */
  onEnded?: () => void;
  onFailed?: () => void;
  className: string;
}) {
  const ref = useRef<HTMLVideoElement>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    const video = ref.current;
    if (!video || paused) return;
    let visible = false;
    const sync = () => {
      if (document.hidden || !visible) return video.pause();
      void video.play().catch((error: Error) => {
        if (!video.isConnected || error.name === "AbortError") return;
        if (error.name === "NotAllowedError") setPaused(true);
        else setFailed(true);
      });
    };
    const observer = new IntersectionObserver((entries) => {
      visible = entries[entries.length - 1].isIntersecting;
      sync();
    });
    observer.observe(video);
    document.addEventListener("visibilitychange", sync);
    return () => {
      observer.disconnect();
      document.removeEventListener("visibilitychange", sync);
      video.pause();
    };
  }, [paused, setPaused]);

  const reportFailure = useEffectEvent(() => onFailed?.());
  useEffect(() => {
    if (failed) reportFailure();
  }, [failed]);

  if (failed) return null;
  return (
    <video
      ref={ref}
      aria-hidden
      muted
      playsInline
      disablePictureInPicture
      loop={!onEnded}
      preload="none"
      tabIndex={-1}
      src={src}
      onEnded={onEnded}
      onError={() => setFailed(true)}
      className={`pointer-events-none absolute inset-0 size-full ${className}`}
    />
  );
}
