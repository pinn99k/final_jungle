import { post } from "./client";

/** 낼 돈은 서버가 계산한 값이다. */
export type Order = {
  orderId: number;
  totalAmount: number;
  orderedAt: string;
};

/**
 * 주문한다. unitPrice는 화면에서 본 가격이고, 지금 가격과 다르면 주문되지 않는다. 같은 requestId로 다시 보내면 새로
 * 주문하지 않고 처음의 답이 온다.
 */
export const placeOrder = (
  requestId: string,
  order: {
    /** 어느 방송에서 샀는지. 이 번호가 있어야 리포트에 잡힌다. */
    broadcastId: number;
    items: { optionId: number; quantity: number; unitPrice: number }[];
  },
) => post<Order>("/orders", order, { "Idempotency-Key": requestId });
