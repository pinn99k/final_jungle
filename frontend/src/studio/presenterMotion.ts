import type { Line } from "./presenterScript.ts";

function smooth(x: number) {
  const v = Math.min(1, Math.max(x, 0));
  return v * v * (3 - 2 * v);
}
function pulse(t: number, start: number, end: number, edge: number) {
  return smooth((t - start) / edge) * smooth((end - t) / edge);
}

const cues = [
  ["wave", "인사", /안녕|반갑|어서\s*오|환영|손을?\s*흔들/gu],
  [
    "beat",
    "가격 강조",
    /가격|할인|특가|혜택|세일|[0-9,만천백억]+\s*원|퍼센트|%/gu,
  ],
  [
    "detail",
    "부분 가리키기",
    /팔걸이|다리|쿠션|등받이|원단|소재|디테일|자세히|여기|가리켜|확대/gu,
  ],
  ["wide", "크기 설명", /넓|크기|길이|폭|너비|깊이|사이즈|인용|양손|두 손/gu],
  ["bow", "감사 인사", /감사|고맙|다음에|또\s*만나|인사드리/gu],
] as const;

// 한 줄 안에서도 해당 표현을 읽을 때만 제스처를 취한다.
export function planGestures(text: string) {
  const matches = cues
    .flatMap(([kind, label, pattern]) =>
      Array.from(text.matchAll(pattern), (m) => ({
        kind,
        label,
        start: m.index,
        end: m.index + m[0].length,
      })),
    )
    .sort((a, b) => a.start - b.start);
  const points: typeof matches = [];
  for (const m of matches) {
    const last = points.at(-1);
    if (
      last &&
      last.kind === m.kind &&
      m.start - last.end < 7 &&
      !/[.?!。]/u.test(text.slice(last.end, m.start))
    ) {
      last.end = m.end;
    } else points.push(m);
  }
  return points.map((cue, i) => {
    const stop = text.slice(cue.end).search(/[.?!。]/u);
    const limit = stop < 0 ? text.length : cue.end + stop + 1;
    const end = Math.min(
      points[i + 1]?.start ?? text.length,
      limit,
      cue.end + 7,
    );
    return { ...cue, end };
  });
}

// 음성이 없는 문장 사이의 긴 쉼을 글자 길이에 포함하지 않는다.
export function speechCursor(
  text: string,
  samples: Float32Array,
  rate: number,
) {
  const hop = Math.max(1, Math.round(rate * 0.02));
  const frames = [0];
  for (let i = 0; i < samples.length; i += hop) {
    let energy = 0;
    for (let k = i; k < Math.min(i + hop, samples.length); k++)
      energy += samples[k] ** 2;
    frames.push(frames.at(-1)! + (energy / hop > 0.000012 ? 1 : 0));
  }
  const letters = Array.from(text.matchAll(/[\p{L}\p{N}]/gu), (m) => m.index);
  return (seconds: number) => {
    if (seconds <= 0 || !letters.length || !frames.at(-1)) return 0;
    const at = (seconds * rate) / hop;
    const i = Math.floor(at);
    if (i >= frames.length - 1) return 1;
    const n =
      ((frames[i] + (frames[i + 1] - frames[i]) * (at - i)) / frames.at(-1)!) *
      letters.length;
    if (n >= letters.length) return 1;
    return (letters[Math.floor(n)] + (n % 1)) / text.length;
  };
}

export function syllable(char: string) {
  const code = char.charCodeAt(0) - 44032;
  return {
    vowel:
      [0, 3, 0, 3, 0, 3, 0, 3, 4, 0, 3, 3, 4, 2, 0, 3, 1, 2, 1, 1, 1][
        Math.floor(code / 28) % 21
      ] ?? 0,
    closed: [6, 7, 8, 17].includes(Math.floor(code / 588)),
  };
}

// 모든 동작은 재생 시각으로 계산한다. 탭이 느려져도 다음 대사로 밀리지 않는다.
export function presenterMotion(
  line: Line,
  time: number,
  progress: number,
  level: number,
) {
  const part = progress * line.text.length;
  const weights = { wave: 0, beat: 0, detail: 0, wide: 0, bow: 0 };
  for (const { kind, start, end } of planGestures(line.text)) {
    const edge = Math.min(2, (end - start) * 0.32);
    const weight = pulse(part, Math.max(0, start - edge * 0.65), end, edge);
    weights[kind] = Math.max(weights[kind], weight);
  }
  const { wave, beat, bow, detail, wide } = weights;
  const show = pulse(progress, 0, 1, 0.14) * (1 - wave) * (1 - bow);
  const phase = time % 3.73;
  const blink = pulse(phase, 1.28, 1.57, 0.122);
  const { vowel, closed } = syllable(line.text.charAt(Math.floor(part)));
  return {
    wave,
    bow,
    detail,
    wide,
    show,
    beat,
    blink,
    vowel,
    open:
      level > 0.012
        ? Math.min(1, Math.sqrt(level) * 1.23) *
          (closed ? smooth((part % 1) / 0.28) : 1)
        : 0,
  };
}
