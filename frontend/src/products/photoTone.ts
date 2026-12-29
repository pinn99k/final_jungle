const TONES = ["apricot", "berry", "mint", "sky", "iris", "honey"] as const;
export type PhotoTone = (typeof TONES)[number];

/** 다른 도메인에서 온 사진은 읽지 않는다. 서명 등이 바뀌어도 같은 사진에 같은 색을 쓴다. */
export function defaultTone(src?: string): PhotoTone {
  if (!src) return "apricot";
  const path = src.split(/[?#]/, 1)[0].split("/").pop() ?? "";
  let n = 0;
  for (const c of path) n = (31 * n + c.charCodeAt(0)) >>> 0;
  return TONES[n % TONES.length];
}

function hueGroup(
  r: number,
  g: number,
  b: number,
  high: number,
  span: number,
): PhotoTone {
  const h =
    (360 +
      60 *
        (high === r
          ? (g - b) / span
          : high === g
            ? 2 + (b - r) / span
            : 4 + (r - g) / span)) %
    360;
  if (h < 15 || h >= 323) return "berry";
  if (h < 39) return "apricot";
  if (h < 74) return "honey";
  if (h < 178) return "mint";
  if (h < 249) return "sky";
  return "iris";
}

/** 흰 스튜디오 배경보다 채도가 높은 부분에 무게를 준다. 무채색은 밝기로 나눈다. */
export function photoTone(pixels: Uint8ClampedArray): PhotoTone {
  const votes: Record<PhotoTone, number> = {
    apricot: 0,
    berry: 0,
    mint: 0,
    sky: 0,
    iris: 0,
    honey: 0,
  };
  let count = 0;
  let dark = 0;
  for (let i = 0; i + 3 < pixels.length; i += 4) {
    if (pixels[i + 3] < 128) continue;
    count++;
    const r = pixels[i],
      g = pixels[i + 1],
      b = pixels[i + 2];
    const high = Math.max(r, g, b);
    const span = high - Math.min(r, g, b);
    if (high < 128) dark++;
    if (high < 40 || span < 22) continue;
    votes[hueGroup(r, g, b, high, span)] += span * span;
  }
  if (!count) return "apricot";
  const winner = TONES.reduce((a, b) => (votes[a] >= votes[b] ? a : b));
  if (votes[winner] < count * 100) return dark > count * 0.2 ? "iris" : "sky";
  return winner;
}
