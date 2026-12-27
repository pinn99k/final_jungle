import { useState } from "react";
import type { Broadcast, BroadcastNotice } from "../api/broadcasts";
import { type Live, useNews } from "../live/useLive";

/**
 * 채팅 맨 위에 붙일 마지막 공지. 방송을 읽는 동안에도 소식이 오므로, 공지 자리가 아니라 방송 화면이 맨 위에서 부른다.
 */
export function useNotice(loaded: Broadcast | undefined, live: Live) {
  const [news, setNews] = useState<BroadcastNotice | null>(null);
  useNews<BroadcastNotice>(live, "NOTICE_CHANGED", (arrived) =>
    setNews((before) => laterNotice(before, arrived)),
  );
  return laterNotice(news, loaded?.notice ?? null);
}

/** 소식이 거꾸로 오거나 소식보다 늦게 읽어도 앞의 공지로 돌아가지 않게 나중에 올린 것을 고른다. */
export function laterNotice(
  a: BroadcastNotice | null,
  b: BroadcastNotice | null,
) {
  if (!a || !b) return a ?? b;
  // 0으로 끝나는 시각은 밀리초 없이 와서 글자로는 견줄 수 없다.
  return Date.parse(b.postedAt) > Date.parse(a.postedAt) ? b : a;
}
