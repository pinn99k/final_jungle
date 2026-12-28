import { fetchMe } from "./auth";
import { ApiError, csrfHeader, get, post } from "./client";

/** 낼 돈은 서버가 계산한 값이다. */
export type Order = {
  orderId: number;
  totalAmount: number;
  orderedAt: string;
};

/** 내 주문 하나. 이름과 가격은 살 때의 것이다. */
export type MyOrder = {
  id: number;
  orderedAt: string;
  /** 마지막으로 취소한 때. 취소한 것이 없으면 null. */
  canceledAt: string | null;
  /** 살 때 낸 금액. 취소해도 그대로다. */
  totalAmount: number;
  /** 그 가운데 취소한 금액. 둘이 같으면 모두 취소한 주문이다. */
  canceledAmount: number;
  /** 방송과 상관없이 샀으면 null. */
  broadcast: { id: number; title: string; hostNickname: string } | null;
  items: MyOrderItem[];
};

export type MyOrderItem = {
  /** 취소할 때 보내는 번호. */
  id: number;
  productId: number;
  name: string;
  imageUrl: string;
  unitPrice: number;
  /** 산 수. 취소해도 그대로다. */
  quantity: number;
  canceledQuantity: number;
};

/** 아직 취소하지 않은 수. */
export const leftOf = ({ quantity, canceledQuantity }: MyOrderItem) =>
  quantity - canceledQuantity;

/** 최근 주문부터 한 묶음. nextBefore를 다시 보내면 다음 묶음이고, 더 없으면 null이다. */
export function fetchMyOrders(before: number | null) {
  return get<{ orders: MyOrder[]; nextBefore: number | null }>(
    before === null ? "/orders" : `/orders?before=${before}`,
  );
}

/** buyerId로 로그인해 있을 때만 고른 것을 고른 수만큼 취소한다. 같은 requestId로 다시 보내도 한 번만 취소된다. */
export async function cancelOrder(
  buyerId: number,
  id: number,
  requestId: string,
  items: { orderItemId: number; quantity: number }[],
) {
  const token = await tokenOf(buyerId);
  return post<MyOrder>(
    `/orders/${id}/cancel`,
    { items },
    { "Idempotency-Key": requestId, ...token },
  );
}

/**
 * buyerId로 로그인해 있을 때만 주문한다. unitPrice는 화면에서 본 가격이고, 지금 가격과 다르면 주문되지 않는다. 같은 requestId로 다시 보내면 새로
 * 주문하지 않고 처음의 답이 온다.
 */
export async function placeOrder(
  buyerId: number,
  requestId: string,
  order: {
    /** 어느 방송에서 샀는지. 이 번호가 있어야 리포트에 잡힌다. 방송과 상관없이 샀으면 null. */
    broadcastId: number | null;
    items: { optionId: number; quantity: number; unitPrice: number }[];
    /** 장바구니에 담긴 것을 산다. 산 것은 장바구니에서 빠지고, 이미 빠졌으면 주문되지 않는다. */
    fromCart?: boolean;
  },
) {
  const token = await tokenOf(buyerId);
  return post<Order>("/orders", order, {
    "Idempotency-Key": requestId,
    ...token,
  });
}

/**
 * 다른 탭에서 로그인한 사람이 바뀌어도 이 탭은 모르고, 서버는 지금 로그인한 사람의 것으로 받는다. 그래서 보내기 직전에
 * 누구인지 묻는다. 물은 뒤에 바뀌어도 걸리게, 로그인하면 바뀌는 토큰을 묻기 전에 받아 그것으로 보낸다.
 */
async function tokenOf(buyerId: number) {
  const token = await csrfHeader();
  const me = await fetchMe();
  if (me === null) throw new ApiError("UNAUTHORIZED", "로그인이 풀렸어요.");
  if (me.id !== buyerId) {
    throw new ApiError("FORBIDDEN", "로그인한 계정이 바뀌었어요.");
  }
  return token;
}
