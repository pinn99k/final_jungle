import { useQueryClient } from "@tanstack/react-query";

type Key = "broadcasts" | "orders" | "products" | "requests";

/** 값을 바꾼 뒤 관련된 조회를 다시 받게 한다. */
export function useRefresh(...keys: Key[]) {
  const queryClient = useQueryClient();
  return () =>
    Promise.all(
      keys.map((key) => queryClient.invalidateQueries({ queryKey: [key] })),
    );
}
