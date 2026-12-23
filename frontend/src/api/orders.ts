import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { changeSampleDeal } from "./broadcasts";
import { ApiError } from "./client";
import { isSample } from "./isSample";
import { changeSampleStock, type Product } from "./products";
import { sampleCorrections, sampleOrders } from "./sampleShop";

// 화면에 필요한 값만 적었다. API 모양을 제안하는 것이 아니다.
export type Order = {
  id: number;
  number: string;
  orderedAt: string;
  /** ADR-0016의 주문 상태 */
  status: "PENDING_PAYMENT" | "PAID" | "CANCELLED";
  product: Product;
  quantity: number;
  /** 방송에서 산 주문이면 그 방송 */
  broadcast?: { id: number; title: string };
  /** 취소한 뒤에도 남는다. */
  corrections: { id: string; message: string }[];
};

export type NewOrder = Pick<Order, "product" | "quantity" | "broadcast">;

// 주문 API(#97)를 붙일 때는 이 파일만 바꾼다. 그 전에는 예시 실행에서만 값이 있고,
// 새 주문과 취소는 새로고침하면 처음으로 돌아간다.
let orders: Order[] = isSample ? sampleOrders : [];

export function useOrders() {
  return useQuery({
    queryKey: ["orders"],
    queryFn: () => orders,
    enabled: isSample,
  });
}

export function useOrder(id: string) {
  return useQuery({
    queryKey: ["orders", id],
    queryFn: () => findOrder(id),
    enabled: isSample,
  });
}

/** 이 방송에서 산 주문. 결제가 끝난 주문만 구매로 본다 (ADR-0016). */
export function usePaidOrders(broadcastId: string) {
  const { data = [] } = useOrders();
  return data.filter(
    (order) =>
      order.status === "PAID" && String(order.broadcast?.id) === broadcastId,
  );
}

export function useCreateOrder() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: async ({ product, quantity, broadcast }: NewOrder) => {
      const id = Math.max(0, ...orders.map((order) => order.id)) + 1;
      const order: Order = {
        id,
        number: `예시-${String(id).padStart(4, "0")}`,
        orderedAt: new Date().toISOString(),
        status: "PAID",
        product,
        quantity,
        broadcast,
        corrections: broadcast ? sampleCorrections : [],
      };
      orders = [order, ...orders];
      changeStock(broadcast?.id, product.id, -quantity);
      return order;
    },
    onSuccess: refresh,
  });
}

export function useCancelOrder(id: string) {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: async () => {
      const { status, broadcast, product, quantity } = findOrder(id);
      // 수량은 한 번만 돌아온다 (ADR-0016).
      if (status === "CANCELLED") return;
      orders = orders.map((order) =>
        String(order.id) === id ? { ...order, status: "CANCELLED" } : order,
      );
      changeStock(broadcast?.id, product.id, quantity);
    },
    onSuccess: refresh,
  });
}

function findOrder(id: string) {
  const order = orders.find((item) => String(item.id) === id);
  if (!order) throw new ApiError("NOT_FOUND", "없는 주문이에요.");
  return order;
}

// 한정 딜이면 그 방송의 딜 수량이, 아니면 일반 재고가 바뀐다.
function changeStock(
  broadcastId: number | undefined,
  productId: number,
  change: number,
) {
  const isDeal =
    broadcastId !== undefined &&
    changeSampleDeal(broadcastId, productId, change);
  if (!isDeal) changeSampleStock(productId, change);
}

// 주문이 바뀌면 남은 수량도 바뀐다.
function useRefresh() {
  const queryClient = useQueryClient();
  return () => {
    void queryClient.invalidateQueries({ queryKey: ["orders"] });
    void queryClient.invalidateQueries({ queryKey: ["broadcasts"] });
    void queryClient.invalidateQueries({ queryKey: ["products"] });
  };
}
