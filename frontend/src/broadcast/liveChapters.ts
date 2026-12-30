export type Mark = { productId: number; topic: string; offsetMs: number };

export function liveChapters(marks: Mark[]) {
  const groups = new Map<number, Map<string, number[]>>();
  for (const { productId, topic, offsetMs } of marks.toSorted(
    (a, b) => a.offsetMs - b.offsetMs,
  )) {
    const topics = groups.get(productId) ?? new Map<string, number[]>();
    const times = topics.get(topic) ?? [];
    if (times.at(-1) !== offsetMs) times.push(offsetMs);
    topics.set(topic, times);
    groups.set(productId, topics);
  }
  return groups;
}
