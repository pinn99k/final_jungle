import { fetchMe } from "./auth";
import { ApiError, csrfHeader, post } from "./client";

/** 낼 돈은 서버가 계산한 값이다. */
export type Order = {
  orderId: number;
  totalAmount: number;
  orderedAt: string;
};

/**
 * buyerId로 로그인해 있을 때만 주문한다. unitPrice는 화면에서 본 가격이고, 지금 가격과 다르면 주문되지 않는다. 같은 requestId로 다시 보내면 새로
 * 주문하지 않고 처음의 답이 온다.
 */
export async function placeOrder(
  buyerId: number,
  requestId: string,
  order: {
    /** 어느 방송에서 샀는지. 이 번호가 있어야 리포트에 잡힌다. */
    broadcastId: number;
    items: { optionId: number; quantity: number; unitPrice: number }[];
  },
) {
  // 다른 탭에서 로그인한 사람이 바뀌어도 이 탭은 모르고, 서버는 지금 로그인한 사람의 주문으로 받는다. 그래서 보내기 직전에
  // 누구인지 묻는다. 물은 뒤에 바뀌어도 걸리게, 로그인하면 바뀌는 토큰을 묻기 전에 받아 그것으로 보낸다.
  const token = await csrfHeader();
  const me = await fetchMe();
  if (me === null) throw new ApiError("UNAUTHORIZED", "로그인이 풀렸어요.");
  if (me.id !== buyerId) {
    throw new ApiError("FORBIDDEN", "로그인한 계정이 바뀌었어요.");
  }
  return post<Order>("/orders", order, {
    "Idempotency-Key": requestId,
    ...token,
  });
}
