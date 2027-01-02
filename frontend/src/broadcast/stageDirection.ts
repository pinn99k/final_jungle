import { directions, type Direction } from "../studio/presenterScript";

export const stageFont = '"SUIT Variable", "Malgun Gothic", sans-serif';
const x = 865,
  y = 66;
const width = 240,
  height = 48;

// 송출 캔버스와 시청 기기에서 같은 위치와 글꼴로 방향을 그린다.
export function drawStageDirection(
  ctx: CanvasRenderingContext2D,
  direction: Direction | undefined,
  photo: boolean,
  color: string,
) {
  ctx.fillStyle = color;
  ctx.font = `800 32px ${stageFont}`;
  ctx.textAlign = "center";
  ctx.textBaseline = "middle";
  const label = direction
    ? (photo ? "상품 사진 · " : "3D · ") + direction
    : "대표 사진";
  ctx.fillText(label, x, y, 530);
}

// 압축으로 생기는 한 픽셀 차이를 줄이기 위해 2×2씩 묶고 밝기는 정규화한다.
function strokes(ctx: CanvasRenderingContext2D) {
  const { data } = ctx.getImageData(0, 0, width, height);
  const values = new Float32Array((width * height) / 4);
  for (let row = 0; row < height; row++) {
    for (let col = 0; col < width; col++) {
      const index = (row >> 1) * (width / 2) + (col >> 1);
      const green = data[4 * (row * width + col) + 1]!;
      values[index] = values[index]! + Math.max(0, 230 - green);
    }
  }
  const norm = Math.sqrt(values.reduce((sum, v) => sum + v * v, 0)) || 1;
  return values.map((v) => v / norm);
}

// 방송 시각과 휴대폰에 보이는 시각은 다르다. 조작을 시작할 때만 재생 중인 영상의 방향 글자를 읽는다.
export function stageYaw(video: HTMLVideoElement | null): number | undefined {
  if (!video || video.readyState < 2 || !video.videoWidth || !video.videoHeight)
    return;
  const canvas = document.createElement("canvas");
  canvas.width = width;
  canvas.height = height;
  const ctx = canvas.getContext("2d", { willReadFrequently: true });
  if (!ctx) return;
  const sx = video.videoWidth / 1280,
    sy = video.videoHeight / 720;
  let frame;
  try {
    ctx.drawImage(
      video,
      (x - width / 2) * sx,
      (y - height / 2) * sy,
      width * sx,
      height * sy,
      0,
      0,
      width,
      height,
    );
    frame = strokes(ctx);
  } catch (error) {
    // 일부 재생 환경에서는 영상의 픽셀을 읽을 수 없다. 원래 영상을 유지한다.
    if (error instanceof DOMException) return;
    throw error;
  }
  ctx.translate(width / 2 - x, height / 2 - y);
  const matches = directions
    .map((direction, i) => {
      const scores = [false, true].map((photo) => {
        ctx.fillStyle = "white";
        ctx.fillRect(x - width / 2, y - height / 2, width, height);
        drawStageDirection(ctx, direction, photo, "black");
        return strokes(ctx).reduce((sum, v, k) => sum + v * frame[k]!, 0);
      });
      return { yaw: i * 90, score: Math.max(...scores) };
    })
    .sort((a, b) => b.score - a.score);
  // 흐린 프레임이나 방향 없는 대표 사진을 임의의 각도로 바꾸지 않는다.
  const best = matches[0]!;
  if (best.score >= 0.85 && best.score - matches[1]!.score >= 0.012)
    return best.yaw;
}
