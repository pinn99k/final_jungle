import { type RefObject, useLayoutEffect, useRef } from "react";

/** 송출 트랙은 그대로 두고 새 영상이 움직이기 전까지만 로컬 미리보기를 가린다. */
export function CameraTransition({
  video,
  changing,
  mirror,
}: {
  video: RefObject<HTMLVideoElement | null>;
  changing: boolean;
  mirror: boolean;
}) {
  const cover = useRef<HTMLDivElement>(null);
  const image = useRef<HTMLCanvasElement>(null);
  useLayoutEffect(() => {
    const source = video.current,
      layer = cover.current,
      canvas = image.current;
    if (!source || !layer || !canvas) return;
    if (changing) {
      layer.hidden = false;
      if (source.readyState >= 2 && source.videoWidth > 0) {
        canvas.width = Math.min(480, source.videoWidth);
        canvas.height = Math.round(
          (source.videoHeight * canvas.width) / source.videoWidth,
        );
        const ctx = canvas.getContext("2d");
        try {
          ctx?.drawImage(source, 0, 0, canvas.width, canvas.height);
        } catch {
          canvas.width = 0;
        }
      }
      return;
    }
    if (layer.hidden) return;
    const clear = () => {
      layer.hidden = true;
      canvas.width = 0;
      canvas.height = 0;
    };
    source.addEventListener("playing", clear, { once: true });
    const timeout = window.setTimeout(clear, 800);
    return () => {
      source.removeEventListener("playing", clear);
      window.clearTimeout(timeout);
      clear();
    };
  }, [video, changing]);
  return (
    <div
      ref={cover}
      hidden
      className="pointer-events-none absolute inset-0 bg-gray-900"
    >
      <canvas
        ref={image}
        aria-hidden
        className="size-full object-contain blur-md"
        style={mirror ? { transform: "scaleX(-1)" } : undefined}
      />
      <p
        role="status"
        className="absolute top-1/2 left-1/2 -translate-1/2 rounded-full bg-gray-900/75 px-3 py-2 text-body-14 font-bold whitespace-nowrap text-white"
      >
        카메라 전환 중
      </p>
    </div>
  );
}
