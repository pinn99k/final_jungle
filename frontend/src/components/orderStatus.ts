import type { Order } from "../api/orders";

export const orderStatusLabels: Record<Order["status"], string> = {
  PENDING_PAYMENT: "결제 확인 중",
  PAID: "결제 완료",
  CANCELLED: "주문 취소됨",
};
