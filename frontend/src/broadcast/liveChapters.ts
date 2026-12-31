export type Mark = { productId: number; topic: string; offsetMs: number };

export function isIntroduction(topic: string) {
  return topic === "상품 소개" || topic === "소개 시작";
}

function viewerTopic(topic: string) {
  if (isIntroduction(topic)) return "상품 소개";
  switch (topic) {
    case "가격·할인":
      return "가격·혜택";
    case "구성품·수량":
    case "크기·길이·두께":
    case "무게":
    case "용량·수납":
    case "사이즈":
      return "구성·규격";
    case "사용법·사용량":
    case "세척·세탁·관리":
    case "보관·접기·휴대":
    case "설치·분리":
    case "배터리·충전·전원":
    case "주의사항·안전":
      return "사용·관리";
    case "배송·교환·환불":
      return "배송·교환";
    default:
      return "상품 특징";
  }
}

export function liveChapters(marks: Mark[]) {
  const groups = new Map<number, Map<string, number[]>>();
  for (const { productId, topic, offsetMs } of marks.toSorted(
    (a, b) => a.offsetMs - b.offsetMs,
  )) {
    const topics = groups.get(productId) ?? new Map<string, number[]>();
    const label = viewerTopic(topic);
    const times = topics.get(label) ?? [];
    // 숨긴 발언으로 60초를 연장하지 않는다. 재소개는 매번 따로 볼 수 있다.
    const lastShown = times.at(-1);
    const interval = label === "상품 소개" ? 0 : 60_000;
    if (lastShown === undefined || offsetMs - lastShown > interval) {
      times.push(offsetMs);
    }
    topics.set(label, times);
    groups.set(productId, topics);
  }
  return groups;
}
