import { useQuery } from "@tanstack/react-query";
import { liveBroadcastsQuery } from "../api/queries";

const REFRESH_MS = 10_000;

/** 방송 중인 방송. 새로 켠 방송이 나타나고 끝난 방송이 빠지도록 화면을 열어 둔 동안 다시 읽는다. */
export const useLiveBroadcasts = () =>
  useQuery({
    ...liveBroadcastsQuery,
    // 가려 둔 동안에는 묻지 않고, 다시 보는 순간 바로 읽는다.
    refetchInterval: REFRESH_MS,
    refetchOnWindowFocus: true,
    refetchOnReconnect: true,
  });
