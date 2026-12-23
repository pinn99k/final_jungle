import { useQueryClient } from "@tanstack/react-query";

type Key = "broadcasts" | "orders" | "products" | "requests";

export function useRefresh(...keys: Key[]) {
  const queryClient = useQueryClient();
  return () =>
    Promise.all(
      keys.map((key) => queryClient.invalidateQueries({ queryKey: [key] })),
    );
}
