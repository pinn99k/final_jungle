import { useQuery } from "@tanstack/react-query";
import { liveBroadcastsQuery } from "../api/queries";

// 상품 목록을 보관하는 동안 끝난 방송은 인기 상품과 신상품에서 함께 표시를 지운다.
export function useOnAir() {
  const { data } = useQuery(liveBroadcastsQuery);
  const active = data && new Set(data.map(({ id }) => id));
  return (id: number | null) => id !== null && (!active || active.has(id));
}
