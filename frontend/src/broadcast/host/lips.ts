// 한마디를 1초에 60칸으로 나눠 입 벌림(level)과 입 모양(wide)을 정한다.
// 소리가 있으면 소리에서, 없으면 한글 모음에서 읽는다.

export type Lips = { level: Float32Array; wide: Float32Array; seconds: number };
const RATE = 60;
const { min, max, abs, sqrt, log, floor, ceil } = Math;

/** 한 칸짜리 대역 거르개. 낮은 소리와 높은 소리의 힘을 견주려고 쓴다. */
function band(data: Float32Array, rate: number, low: number, high: number) {
  const a = 1 - Math.exp((-2 * Math.PI * high) / rate),
    b = 1 - Math.exp((-2 * Math.PI * low) / rate);
  const out = new Float32Array(data.length);
  let p = 0,
    q = 0,
    r = 0;
  for (let i = 0; i < data.length; i++) {
    p += (data[i] - p) * a;
    q += (p - q) * a;
    r += (q - r) * b;
    out[i] = q - r;
  }
  return out;
}

function power(data: Float32Array, rate: number, frames: number) {
  const out = new Float32Array(frames),
    half = floor(rate * 0.018);
  for (let k = 0; k < frames; k++) {
    const mid = floor((k / RATE) * rate);
    let sum = 0;
    for (let i = max(0, mid - half); i < min(data.length, mid + half); i++)
      sum += data[i] * data[i];
    out[k] = sqrt(sum / (half * 2));
  }
  return out;
}

const at = (sorted: Float32Array, k: number) =>
  sorted[floor((sorted.length - 1) * k)] ?? 0;

/** 소리에서 읽는다. "이, 에"는 높은 쪽이, "오, 우"는 낮은 쪽이 세다. */
export function fromSound(data: Float32Array, rate: number): Lips {
  const seconds = data.length / rate,
    frames = ceil(seconds * RATE) + 1;
  const loud = power(data, rate, frames);
  const low = power(band(data, rate, 250, 950), rate, frames);
  const high = power(band(data, rate, 1700, 3300), rate, frames);
  const top = at(Float32Array.from(loud).sort(), 0.93) || 1;
  const ratio = loud.map((_, k) => log((high[k] + 1e-6) / (low[k] + 1e-6)));
  const voiced = Float32Array.from(
    ratio.filter((_, k) => loud[k] > top * 0.18),
  ).sort();
  const from = at(voiced, 0.12),
    middle = at(voiced, 0.5),
    to = at(voiced, 0.88);
  const level = loud.map((x) => min(1, max(0, x / top - 0.06) * 1.12));
  const wide = ratio.map((x) =>
    max(
      -1,
      min(
        1,
        x < middle
          ? (x - middle) / (middle - from || 1)
          : (x - middle) / (to - middle || 1),
      ),
    ),
  );
  // 조금 둥글려 떨림을 없앤다
  for (let k = 1; k < frames; k++)
    wide[k] = wide[k - 1] + (wide[k] - wide[k - 1]) * 0.4;
  return { level, wide, seconds };
}

/** 가운뎃소리 21개의 [벌림, 모양]. ㅏ ㅐ ㅑ ㅒ ㅓ ㅔ ㅕ ㅖ ㅗ ㅘ ㅙ ㅚ ㅛ ㅜ ㅝ ㅞ ㅟ ㅠ ㅡ ㅢ ㅣ */
const VOWEL = [
  [1, 0.1],
  [0.7, 0.7],
  [1, 0.2],
  [0.7, 0.7],
  [0.75, -0.2],
  [0.6, 0.8],
  [0.75, 0],
  [0.6, 0.8],
  [0.65, -0.9],
  [0.95, -0.2],
  [0.7, 0.2],
  [0.6, -0.4],
  [0.65, -0.9],
  [0.4, -1],
  [0.75, -0.4],
  [0.6, 0.1],
  [0.4, -0.3],
  [0.4, -1],
  [0.3, 0.4],
  [0.35, 0.8],
  [0.4, 1],
];

/** 소리가 없을 때 글자에서 읽는다. 쉼표와 마침표에서는 입을 다문다. */
export function fromText(text: string, seconds: number): Lips {
  const parts: { vowel: number; long: number }[] = [];
  for (const letter of text) {
    const code = letter.charCodeAt(0) - 0xac00;
    if (code >= 0 && code < 11172)
      parts.push({ vowel: floor((code % 588) / 28), long: 1 });
    else if (/[0-9A-Za-z%]/.test(letter))
      parts.push({ vowel: floor(parts.length * 7) % 21, long: 1.2 });
    else if (/[.,!?]/.test(letter)) parts.push({ vowel: -1, long: 1.8 });
    else parts.push({ vowel: -1, long: 0.25 });
  }
  const total = parts.reduce((sum, { long }) => sum + long, 0) || 1;
  const frames = ceil(seconds * RATE) + 1,
    level = new Float32Array(frames),
    wide = new Float32Array(frames);
  let from = 0;
  for (const { vowel, long } of parts) {
    const until = from + (long / total) * seconds;
    for (let k = floor(from * RATE); k < min(frames, until * RATE); k++) {
      const u = (k / RATE - from) / (until - from),
        [open, shape] = VOWEL[vowel] ?? [0, 0];
      level[k] = open * 0.85 * max(0, 1 - pow4(abs(u - 0.5) * 2));
      wide[k] = shape;
    }
    from = until;
  }
  return { level, wide, seconds };
}
const pow4 = (x: number) => x * x * x * x;

export function lipsAt(lips: Lips, seconds: number) {
  const k = floor(seconds * RATE);
  return { level: lips.level[k] ?? 0, wide: lips.wide[k] ?? 0 };
}
