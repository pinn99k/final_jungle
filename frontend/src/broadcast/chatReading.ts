export function unreadAfter(
  chats: readonly { id: number; arrival?: number }[],
  lastRead?: number,
  lastAnswer = 0,
) {
  if (lastRead === undefined) return { count: 0, first: undefined };
  // 답변의 번호는 문의 번호이므로 채팅 번호와 비교할 수 없다.
  const unread = chats.filter((chat) =>
    chat.arrival === undefined ? chat.id > lastRead : chat.arrival > lastAnswer,
  );
  const first = unread[0];
  return {
    count: unread.length,
    first: first?.arrival === undefined ? first?.id : "answer-" + first.id,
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
