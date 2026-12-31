export function unreadAfter(
  chats: readonly { id: number }[],
  lastRead?: number,
) {
  if (lastRead === undefined) return { count: 0, first: undefined };
  const index = chats.findIndex((chat) => chat.id > lastRead);
  return {
    count: index === -1 ? 0 : chats.length - index,
    first: chats[index]?.id,
  };
}
export function sinceChat(now: number, started: string | null, offset: number) {
  if (!started) return;
  const seconds = Math.floor((now - Date.parse(started) - offset) / 1000);
  if (!Number.isFinite(seconds)) return;
  // 시계는 15초마다 갱신하므로 그 사이 도착한 글은 계산상 몇 초 뒤일 수 있다.
  if (seconds < 60) return "방금";
  if (seconds < 3600) return Math.floor(seconds / 60) + "분 전";
  return Math.floor(seconds / 3600) + "시간 전";
}
