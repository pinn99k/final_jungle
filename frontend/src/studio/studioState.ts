import type { BroadcastStatus } from "../api/broadcasts";

/** 시작 요청을 보낸 탭은 응답보다 시작 소식을 먼저 받아도 송출을 이어 간다. */
export type LocalStatus = BroadcastStatus | "STARTING";

export function studioState(
  local: LocalStatus,
  seen: BroadcastStatus | undefined,
  started: boolean,
  ended: boolean,
) {
  // 종료는 되돌릴 수 없다. 뒤늦게 온 시작 소식이나 응답으로 다시 켜지 않는다.
  if (ended || local === "ENDED" || seen === "ENDED")
    return { now: "ENDED", otherTab: false } as const;

  if (started || local === "LIVE" || seen === "LIVE")
    return { now: "LIVE", otherTab: local === "SCHEDULED" } as const;

  return { now: "SCHEDULED", otherTab: false } as const;
}
