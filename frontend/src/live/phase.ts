import type { Broadcast } from "../api/broadcasts";

/** 시청 화면의 네 상태. 끊김은 방송 상태가 아니라 이 화면의 연결 상태다. */
export type LivePhase = "before" | "live" | "lost" | "ended";

export function livePhase(
  status: Broadcast["status"],
  connected: boolean,
): LivePhase {
  if (status === "SCHEDULED") return "before";
  if (status === "ENDED") return "ended";
  return connected ? "live" : "lost";
}
