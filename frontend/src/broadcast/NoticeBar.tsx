import type { BroadcastNotice } from "../api/broadcasts";
import { NoticeIcon } from "../ui/icons";

/** 채팅 맨 위에 붙는 공지. 채팅이 올라가도 그 자리에 있다. 보일 공지가 없으면 null. */
export function NoticeBar({ notice }: { notice: BroadcastNotice | null }) {
  return (
    // 빈 채로도 둔다. 처음부터 있어야 새 공지가 왔을 때 화면 읽기 프로그램이 읽어 준다.
    <div role="status" className="shrink-0">
      {notice && (
        // 낮은 화면에서 긴 공지가 채팅을 다 밀어내지 않게 높이를 묶고 안에서 넘긴다.
        <p className="max-h-[12dvh] overflow-y-auto border-b border-honey/35 bg-cream px-4 py-2 text-body-14 break-keep wrap-anywhere">
          <b className="mr-2 inline-flex items-center gap-1 align-bottom text-fruit-ink">
            <NoticeIcon className="size-5" />
            공지
          </b>
          {notice.body}
        </p>
      )}
    </div>
  );
}
