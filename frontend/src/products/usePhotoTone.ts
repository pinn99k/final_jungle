import { useState, type SyntheticEvent } from "react";
import { defaultTone, photoTone, type PhotoTone } from "./photoTone";

/** 이미 받은 한 장만 작게 펼친다. 추가 요청이나 사진 저장 없이 브라우저 안에서 끝낸다. */
function readTone(image: HTMLImageElement): PhotoTone | undefined {
  try {
    if (new URL(image.currentSrc || image.src).origin !== location.origin)
      return;
    const canvas = document.createElement("canvas");
    canvas.width = canvas.height = 20;
    const context = canvas.getContext("2d");
    if (!context) return;
    context.drawImage(image, 0, 0, 20, 20);
    return photoTone(context.getImageData(0, 0, 20, 20).data);
  } catch {
    // 리디렉션, 추적 차단 등으로 읽을 수 없는 경우도 사진은 그대로 보여 준다.
    return;
  }
}

export function usePhotoTone(src?: string) {
  const [sample, setSample] = useState<{ src: string; tone: PhotoTone }>();
  const tone = sample && sample.src === src ? sample.tone : defaultTone(src);
  const samplePhoto = ({ currentTarget }: SyntheticEvent<HTMLImageElement>) => {
    if (!src) return;
    const picked = readTone(currentTarget);
    if (picked) setSample({ src, tone: picked });
  };
  return { tone, samplePhoto };
}
