import { useEffect } from "react";
import { isSample } from "../api/isSample";
import {
  sampleEvents,
  sampleLostBroadcastId,
  sampleWarnings,
} from "../api/sample";
import { openRealtime } from "./realtime";
import { useLiveStore } from "./store";

/** 방송 중이면 실시간 연결을 열고, 화면을 떠나면 끊고 비운다. */
export function useLiveConnection(
  broadcastId: string,
  live: boolean,
  role: "viewer" | "host",
) {
  useEffect(() => {
    if (!live) return;
    const { receive, setConnection, reset } = useLiveStore.getState();
    if (isSample) {
      sampleEvents.forEach(receive);
      if (role === "host") sampleWarnings.forEach(receive);
      setConnection(broadcastId === sampleLostBroadcastId ? "lost" : "member");
      return reset;
    }
    const { close } = openRealtime(broadcastId, {
      onChange: setConnection,
      // 채팅(#99), 안내(#94), 쇼호스트 경고(#93)를 만들 때 여기서 화면 모양으로 바꿔 receive에 넣는다.
      onMessage: ({ type }) => console.warn("아직 화면에 없는 메시지:", type),
    });
    return () => {
      close();
      reset();
    };
  }, [broadcastId, live, role]);
}
