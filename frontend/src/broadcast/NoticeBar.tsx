import { useState } from "react";
import type { BroadcastNotice } from "../api/broadcasts";
import { NoticeIcon } from "../ui/icons";

/** 채팅 맨 위에 붙는 공지. 채팅이 올라가도 그 자리에 있다. 보일 공지가 없으면 null. */
export function NoticeBar({
  notice,
  viewer = false,
}: {
  notice: BroadcastNotice | null;
  viewer?: boolean;
}) {
  const [initial] = useState(notice?.postedAt);
  return (
    // 빈 채로도 둔다. 처음부터 있어야 새 공지가 왔을 때 화면 읽기 프로그램이 읽어 준다.
    <div
      role="status"
      className={`shrink-0 ${notice ? "border-b border-gray-200 bg-brand-50 py-2" : ""} ${viewer && notice ? "viewer-notice" : ""}`}
    >
      {notice && (
        // 낮은 화면에서 긴 공지가 채팅을 다 밀어내지 않게 높이를 묶고 안에서 넘긴다.
        <p
          key={notice.postedAt}
          data-new-notice={notice.postedAt !== initial || undefined}
          tabIndex={0}
          className={`overflow-y-auto px-4 text-body-14 break-keep wrap-anywhere focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-brand-600 ${viewer ? "max-h-10 leading-5 lg:max-h-[calc(12dvh-17px)] [@media(height<35rem)]:max-h-5" : "max-h-[calc(12dvh-17px)]"}`}
        >
          <b className="mr-2 inline-flex items-center gap-1 align-bottom text-brand-600">
            <NoticeIcon className="size-5" />
            공지
          </b>
          {notice.body}
        </p>
      )}
    </div>
  );
}
