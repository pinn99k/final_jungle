export type ProductLight = "dark" | "neutral" | "bright";

// 첫 프레임에서 투명한 배경을 빼고 상품의 밝기만 잰다. 작은 반사광은 중앙값에 영향을 덜 준다.
export function productLight(pixels: Uint8ClampedArray): ProductLight {
  const values: number[] = [];
  for (let i = 0; i < pixels.length; i += 4) {
    if (pixels[i + 3]! < 128) continue;
    values.push(
      pixels[i]! * 0.2126 + pixels[i + 1]! * 0.7152 + pixels[i + 2]! * 0.0722,
    );
  }
  if (!values.length) return "neutral";
  values.sort((a, b) => a - b);
  const middle = values[Math.floor(values.length / 2)]!;
  return middle < 108 ? "dark" : middle > 184 ? "bright" : "neutral";
}

export function sampleLight(canvas: HTMLCanvasElement): ProductLight {
  const sample = document.createElement("canvas");
  sample.width = sample.height = 48;
  const ctx = sample.getContext("2d", { willReadFrequently: true });
  if (!ctx) return "neutral";
  try {
    ctx.drawImage(canvas, 0, 0, 48, 48);
    return productLight(ctx.getImageData(0, 0, 48, 48).data);
  } catch (error) {
    if (error instanceof DOMException) return "neutral";
    throw error;
  }
}
