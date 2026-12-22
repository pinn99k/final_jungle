import { type Broadcast, useBroadcasts } from "./broadcasts";
import { isSample } from "./isSample";
import { sampleLatestWarnings } from "./sampleShop";

// 화면에 필요한 값만 적었다. API 모양을 제안하는 것이 아니다.
export type LatestWarning = { reason: string; quote: string; at: string };
export type MonitoredBroadcast = Broadcast & { latestWarning?: LatestWarning };

const warnings = isSample ? sampleLatestWarnings : {};

/** 방송 중인 방송. 최근에 경고를 받은 방송이 먼저 온다. */
export function useMonitoredBroadcasts(): MonitoredBroadcast[] {
  const { data = [] } = useBroadcasts();
  return data
    .filter((broadcast) => broadcast.status === "LIVE")
    .map((broadcast) => ({
      ...broadcast,
      latestWarning: warnings[broadcast.id],
    }))
    .toSorted((a, b) => warnedAt(b) - warnedAt(a));
}

const warnedAt = ({ latestWarning }: MonitoredBroadcast) =>
  latestWarning ? Date.parse(latestWarning.at) : 0;
