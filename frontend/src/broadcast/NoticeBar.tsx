import { useState } from "react";
import type { Broadcast, BroadcastNotice } from "../api/broadcasts";
import { type Live, useNews } from "../live/useLive";

type Props = { broadcast: Broadcast; live: Live };

/** 채팅 맨 위에 붙는 공지. 채팅이 올라가도 그 자리에 있고, 방송이 끝나면 내려간다. */
export function NoticeBar({ broadcast, live }: Props) {
  const [news, setNews] = useState<BroadcastNotice | null>(null);
  // 소식이 거꾸로 오거나 소식보다 늦게 읽어도 앞의 공지로 돌아가지 않는다.
  useNews<BroadcastNotice>(live, "NOTICE_CHANGED", (arrived) =>
    setNews((before) => later(before, arrived)),
  );
  const notice = later(news, broadcast.notice);

  return (
    // 빈 채로도 둔다. 처음부터 있어야 새 공지가 왔을 때 화면 읽기 프로그램이 읽어 준다.
    <div role="status" className="shrink-0">
      {broadcast.status === "LIVE" && notice && (
        <p className="border-b border-dark-line bg-dark-panel px-4 py-3 text-body-14 wrap-anywhere">
          <b className="mr-2 text-brand-400">공지</b>
          {notice.body}
        </p>
      )}
    </div>
  );
}

function later(a: BroadcastNotice | null, b: BroadcastNotice | null) {
  if (!a || !b) return a ?? b;
  // 0으로 끝나는 시각은 밀리초 없이 와서 글자로는 견줄 수 없다.
  return Date.parse(b.postedAt) > Date.parse(a.postedAt) ? b : a;
}
