import { useState } from "react";
import type { Broadcast } from "../api/broadcasts";
import type { HostLine, HostNotice } from "../api/hostLines";
import { type Live, useNews } from "../live/useLive";

/** noticedAt은 이 화면이 소식을 받은 때(ms)다. */
export type Noticed = HostNotice & { noticedAt: number };

/** AI 진행자가 지금 하는 말과, 알아채고 아직 답하지 않은 손님의 글. */
export function useHostLine(loaded: Broadcast | undefined, live: Live) {
  const [news, setNews] = useState<{ sentAt: number; line: HostLine }>();
  const [noticed, setNoticed] = useState<Noticed | null>(null);
  useNews<HostLine>(live, "HOST_LINE", (line) => {
    // 읽어 온 말과 소식 가운데 나중에 시작한 말을 고른다.
    setNews((before) =>
      before && before.sentAt >= line.startedAt
        ? before
        : {
            sentAt: line.startedAt,
            // 보는 사람의 시계가 서버와 달라도 입과 자막이 맞게, 받은 때를 시작으로 삼는다.
            line: { ...line, startedAt: Date.now() },
          },
    );
    // 답하는 동안 온 다른 글은 그 답이 나올 때까지 남긴다. 답 없이 대본으로 돌아가면 치운다.
    setNoticed((before) =>
      before && line.replyTo && line.replyTo.text !== before.text
        ? before
        : null,
    );
  });
  useNews<HostNotice>(live, "HOST_NOTICED", (notice) =>
    setNoticed({ ...notice, noticedAt: Date.now() }),
  );
  const read = loaded?.hostLine ?? null;
  const line = !news
    ? read
    : read && read.startedAt > news.sentAt
      ? read
      : news.line;
  return { line, noticed };
}
