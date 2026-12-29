import type { QueryClient, QueryKey } from "@tanstack/react-query";
import type { BroadcastStatus } from "../api/broadcasts";

/**
 * 시작 요청을 보낸 탭의 로컬 상태.
 * - STARTING: 시작 요청이 진행 중. 응답보다 시작 소식을 먼저 받아도 송출을 이어 간다.
 * - START_UNKNOWN: 응답만 잃어 서버가 켰는지 모르는 상태. 소식이나 재조회로 방송 중임을 확인하면 이 탭이 송출을 이어 간다.
 */
export type LocalStatus = BroadcastStatus | "STARTING" | "START_UNKNOWN";

/** 서버가 시작을 거절한 것이 아니라 응답만 잃었을 수 있는 오류 코드. */
const UNCERTAIN_START_CODES = new Set(["NETWORK", "BAD_RESPONSE"]);

/**
 * 시작 요청이 실패했을 때 다음 로컬 상태를 정한다.
 * 서버가 명시적으로 거절한 오류는 SCHEDULED로 되돌리고, 응답 유실은 이미 확인된 방송 상태나 추후 확인을 따르도록 남긴다.
 */
export function localAfterStartFailure(
  errorCode: string,
  seen: BroadcastStatus | undefined,
  started: boolean,
  ended: boolean,
): LocalStatus {
  if (ended || seen === "ENDED") return "ENDED";
  if (UNCERTAIN_START_CODES.has(errorCode)) {
    return started || seen === "LIVE" ? "LIVE" : "START_UNKNOWN";
  }
  return "SCHEDULED";
}

/** 실패 전에 요청한 답과 상품 변경으로 갱신한 캐시는 방송 시작 여부를 확인해 주지 못한다. */
export function watchStartResult(
  client: QueryClient,
  queryKey: QueryKey,
  confirm: (status: BroadcastStatus) => void,
) {
  const cache = client.getQueryCache();
  const broadcast = cache.find<{ status: BroadcastStatus }>({ queryKey });
  if (!broadcast) return;

  let requested = false;
  return cache.subscribe((event) => {
    if (event.type !== "updated" || event.query !== broadcast) return;
    if (event.action.type === "fetch") requested = true;
    if (!requested || event.action.type !== "success" || event.action.manual)
      return;
    if (broadcast.state.data) confirm(broadcast.state.data.status);
  });
}

/** 응답을 잃은 뒤 다시 읽은 서버 상태로 미확정 상태를 정리한다. */
export function resolveUnknownStart(
  local: LocalStatus,
  actual: BroadcastStatus,
): LocalStatus {
  return local === "START_UNKNOWN" ? actual : local;
}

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
