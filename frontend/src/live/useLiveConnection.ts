import { useEffect } from "react";
import { isSample } from "../api/isSample";
import {
  sampleEvents,
  sampleLostBroadcastId,
  sampleWarnings,
} from "../api/sample";
import { useLiveStore } from "./store";

/**
 * 방송 중이면 채팅·안내·경고를 저장소에 넣고, 화면을 떠나면 비운다.
 * 실시간 연결(#94)을 붙이면 이 파일만 바꾼다. 경고는 쇼호스트에게만 간다.
 */
export function useLiveConnection(
  broadcastId: string,
  live: boolean,
  role: "viewer" | "host",
) {
  useEffect(() => {
    if (!isSample || !live) return;
    const { receive, setConnected, reset } = useLiveStore.getState();
    sampleEvents.forEach(receive);
    if (role === "host") sampleWarnings.forEach(receive);
    setConnected(broadcastId !== sampleLostBroadcastId);
    return reset;
  }, [broadcastId, live, role]);
}
