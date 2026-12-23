import type { Broadcast } from "../api/broadcasts";

/** 시청 화면의 방송 상태. 채팅과 안내의 연결이 끊긴 것은 여기에 넣지 않는다. 영상과 구매는 그 연결을 쓰지 않는다. */
export type LivePhase = "before" | "live" | "ended";

const phases: Record<Broadcast["status"], LivePhase> = {
  SCHEDULED: "before",
  LIVE: "live",
  ENDED: "ended",
};

export function livePhase(status: Broadcast["status"]): LivePhase {
  return phases[status];
}
