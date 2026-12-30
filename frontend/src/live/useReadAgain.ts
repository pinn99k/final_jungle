import { type QueryKey, useQueryClient } from "@tanstack/react-query";
import { useEffect } from "react";
import type { Live } from "./useLive";

/**
 * 소식으로 바뀌는 값은 듣기 시작할 때마다 다시 읽는다. 처음 이어졌을 때와 끊겼다 이어졌을 때, 그 사이에 바뀐 것을 놓치지
 * 않는다.
 */
export function useReadAgain(
  { listening }: Pick<Live, "listening">,
  queryKey: QueryKey,
) {
  const client = useQueryClient();
  const key = JSON.stringify(queryKey);

  useEffect(() => {
    if (listening === 0) return;
    const filter = { queryKey: JSON.parse(key) as QueryKey };
    // 듣기 전에 보낸 요청이 아직 오는 중이면 Query는 새로 묻지 않고 그 답을 쓴다. 옛 답일 수 있어 버리고 새로 묻는다.
    void client
      .cancelQueries(filter)
      .then(() => client.refetchQueries({ ...filter, type: "active" }));
  }, [client, listening, key]);
}
