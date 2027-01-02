export const directions = ["정면", "측면", "후면"] as const;
export type Direction = (typeof directions)[number];
export type Line = { direction: Direction; text: string };

// 네 장은 정면·후면·왼쪽·오른쪽 순서다. 대본의 측면에는 오른쪽을 쓴다.
export function scriptPhotos(ordered: string[]) {
  if (ordered.length === 4) return [ordered[0], ordered[3], ordered[1]];
  if (ordered.length === 3) return ordered;
  return ordered.slice(0, 1);
}

export const presenterCards = [
  { id: "fashion", label: "패션 · 아이보리 재킷" },
  { id: "appliance", label: "가전 · 네이비 재킷" },
] as const;
export type PresenterCard = (typeof presenterCards)[number]["id"];

// 팀 대사 형식이 정해질 때까지 판매자가 쓴 문장의 끝맺음만 사용한다.
export function expression(text: string) {
  const end = text.trimEnd();
  if (/[?？]$/.test(end)) return "question";
  if (
    /[!！]$/.test(end) ||
    /(?:안녕하세요|반가워요|고마워요|감사합니다)[.]?$/.test(end)
  )
    return "smile";
  return "calm";
}

const unspoken = /[\p{C}\p{Z}]/u;

export function sampleScript(product: { name: string; price: number }): Line[] {
  const name = product.name.replace(/[\p{C}\p{Z}]+/gu, " ").trim();
  return [
    {
      direction: "정면",
      text:
        name && name.length <= 50
          ? `지금 보시는 상품은 ${name}입니다. 정면부터 함께 볼게요.`
          : "지금 소개할 상품의 정면부터 함께 볼게요.",
    },
    {
      direction: "측면",
      text: "이번에는 옆모습이에요. 측면에서 보이는 모양도 살펴보세요.",
    },
    {
      direction: "후면",
      text: `마지막으로 뒷모습을 보여 드릴게요. 가격은 ${product.price.toLocaleString("ko-KR")}원입니다.`,
    },
  ];
}

export function validScript(lines: Line[]) {
  return (
    lines.length === 3 &&
    lines.every(
      ({ text, direction }) =>
        directions.includes(direction) &&
        text.trim().length > 0 &&
        text.length <= 80 &&
        !unspoken.test(text.replaceAll(" ", "")),
    )
  );
}

// 각 대사의 시작은 타이머 대신 디코딩한 음성의 재생 시각에서 구한다.
export function currentLine(starts: number[], seconds: number) {
  return Math.max(
    0,
    starts.findLastIndex((start) => start <= seconds),
  );
}

export function mouth(
  samples: Float32Array,
  sampleRate: number,
  seconds: number,
) {
  const start = Math.floor(seconds * sampleRate);
  if (start < 0 || start >= samples.length) return 0;
  const end = Math.min(samples.length, start + Math.ceil(sampleRate / 30));
  let sum = 0;
  for (let i = start; i < end; i++) sum += samples[i] * samples[i];
  return Math.min(1, Math.sqrt(sum / (end - start)) * 8);
}
