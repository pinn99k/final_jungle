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

const chatClock = new Intl.DateTimeFormat("ko-KR", {
  timeZone: "Asia/Seoul",
  hourCycle: "h23",
  hour: "2-digit",
  minute: "2-digit",
});

/** 서버가 준 방송 기준 경과 시간을 글을 보낸 한국 시각으로 바꾼다. */
export function chatTime(startedAt: string | null, offsetMs: number) {
  if (!startedAt) return;
  const sentAt = new Date(Date.parse(startedAt) + offsetMs);
  if (!Number.isFinite(sentAt.getTime())) return;
  return chatClock.format(sentAt);
}
