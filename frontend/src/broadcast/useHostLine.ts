import { useState } from "react";
import type { Broadcast } from "../api/broadcasts";
import type { HostLine } from "../api/hostLines";
import { type Live, useNews } from "../live/useLive";

/** AI 진행자가 지금 하는 말. 읽은 것과 소식 가운데 나중에 시작한 말을 고른다. */
export function useHostLine(loaded: Broadcast | undefined, live: Live) {
  const [news, setNews] = useState<{ sentAt: number; line: HostLine }>();
  useNews<HostLine>(live, "HOST_LINE", (line) =>
    setNews((before) =>
      before && before.sentAt >= line.startedAt
        ? before
        : {
            sentAt: line.startedAt,
            // 보는 사람의 시계가 서버와 달라도 입과 자막이 맞게, 받은 때를 시작으로 삼는다.
            line: { ...line, startedAt: Date.now() },
          },
    ),
  );
  const read = loaded?.hostLine ?? null;
  if (!news) return read;
  return read && read.startedAt > news.sentAt ? read : news.line;
}
