const LONGEST_PX = 1200;
const MAX_BYTES = 1024 * 1024;

/**
 * 휴대폰 사진은 한 장에 몇 MB라 줄여서 올린다. 새로 그리므로 사진에 든 찍은 위치도 함께 지워진다. 브라우저가 열 수 없는
 * 파일이면 실패한다.
 */
export async function shrinkPhoto(file: File): Promise<Blob> {
  const photo = await createImageBitmap(file);
  const scale = Math.min(1, LONGEST_PX / Math.max(photo.width, photo.height));
  const canvas = document.createElement("canvas");
  canvas.width = Math.max(1, Math.round(photo.width * scale));
  canvas.height = Math.max(1, Math.round(photo.height * scale));
  const context = canvas.getContext("2d");
  if (!context) throw new Error("사진을 그릴 수 없습니다.");
  // JPEG에는 투명이 없어 그대로 두면 검게 나온다.
  context.fillStyle = "white";
  context.fillRect(0, 0, canvas.width, canvas.height);
  context.drawImage(photo, 0, 0, canvas.width, canvas.height);
  photo.close();

  for (const quality of [0.85, 0.6, 0.3]) {
    const jpeg = await toJpeg(canvas, quality);
    if (jpeg && jpeg.size <= MAX_BYTES) return jpeg;
  }
  throw new Error("사진을 줄이지 못했습니다.");
}

const toJpeg = (canvas: HTMLCanvasElement, quality: number) =>
  new Promise<Blob | null>((resolve) =>
    canvas.toBlob(resolve, "image/jpeg", quality),
  );
