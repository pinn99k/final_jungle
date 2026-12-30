import { useQuery } from "@tanstack/react-query";
import { liveBroadcastsQuery } from "../api/queries";

const CHECK_MS = 10_000;

/** 결과를 보는 동안 끝난 방송을 내린다. 결과를 받은 뒤에 읽은 목록만 믿는다. */
export function useOnAir(foundAt: number) {
  const { data: broadcasts, dataUpdatedAt } = useQuery({
    ...liveBroadcastsQuery,
    refetchInterval: CHECK_MS,
    refetchOnWindowFocus: true,
  });
  return (id: number) =>
    !broadcasts ||
    dataUpdatedAt <= foundAt ||
    broadcasts.some((broadcast) => broadcast.id === id);
}
