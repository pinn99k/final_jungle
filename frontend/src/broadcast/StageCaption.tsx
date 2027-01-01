import { useLayoutEffect, useRef, type RefObject } from "react";

// presenterStage의 1280×720 영상에는 승인된 대사가 이미 들어 있다.
// 글자가 닿지 않는 자막 양쪽 여백에서 줄 수에 따라 달라지는 윗변을 찾는다.
const bottom = 704;
const rows = 112;

export function StageCaption({
  video,
}: {
  video: RefObject<HTMLVideoElement | null>;
}) {
  const caption = useRef<HTMLCanvasElement>(null);
  useLayoutEffect(() => {
    const source = video.current;
    const strip = caption.current;
    if (!source || !strip) return;
    const probe = document.createElement("canvas");
    probe.width = 2;
    probe.height = rows;
    const check = probe.getContext("2d", { willReadFrequently: true });
    const ctx = strip.getContext("2d");
    if (!check || !ctx) return;
    function update() {
      if (
        !source ||
        !strip ||
        !check ||
        !ctx ||
        source.readyState < 2 ||
        !source.videoWidth ||
        !source.videoHeight
      )
        return;
      const sx = source.videoWidth / 1280,
        sy = source.videoHeight / 720;
      try {
        for (const [i, x] of [46, 1226].entries())
          check.drawImage(
            source,
            x * sx,
            (bottom - rows * 2) * sy,
            8 * sx,
            rows * 2 * sy,
            i,
            0,
            1,
            rows,
          );
        const pixels = check.getImageData(0, 0, 2, rows).data;
        let top = rows - 4;
        while (
          top > 0 &&
          pixels[top * 8 + 1]! < 126 &&
          pixels[top * 8 + 5]! < 126
        )
          top--;
        const height = (rows - top) * 2;
        if (height < 50 || top === 0) {
          strip.hidden = true;
          return;
        }
        if (Math.abs(strip.height - height) > 4) strip.height = height;
        ctx.drawImage(
          source,
          24 * sx,
          (bottom - strip.height) * sy,
          1232 * sx,
          strip.height * sy,
          0,
          0,
          strip.width,
          strip.height,
        );
        strip.hidden = false;
      } catch (error) {
        if (!(error instanceof DOMException)) throw error;
        // 이전 대사를 남기지 않는다. ‘AI 설명으로’에서 송출된 원래 영상과 자막을 볼 수 있다.
        strip.hidden = true;
      }
    }
    update();
    source.addEventListener("timeupdate", update);
    source.addEventListener("playing", update);
    return () => {
      source.removeEventListener("timeupdate", update);
      source.removeEventListener("playing", update);
    };
  }, [video]);
  return (
    <canvas
      ref={caption}
      hidden
      width={1232}
      height={70}
      className="stage-caption"
      role="img"
      aria-label="현재 방송의 AI 쇼호스트 자막"
    />
  );
}
