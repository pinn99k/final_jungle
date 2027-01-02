import type { Delivery } from "./addresses";
import { fetchMe, tokenOf } from "./auth";
import {
  ApiError,
  csrfHeader,
  get,
  PAYMENT_TIMEOUT_MS,
  post,
  readCsrfCookie,
} from "./client";
import {
  readMyOrdersWithGuard,
  type ReadMyOrdersOptions,
} from "../order/myOrdersGuard";

/** 낼 돈은 서버가 계산한 값이다. */
export type Order = {
  orderId: number;
  totalAmount: number;
  orderedAt: string;
  /** 아직 결제하지 않았으면 결제창을 여는 데 쓸 것. 결제가 끝났으면 null. */
  payment: ToPay | null;
};

export type ToPay = {
  /** 결제 번호. 토스에는 주문 번호로 보낸다. */
  id: string;
  clientKey: string;
  orderName: string;
  /** 이때까지 재고를 잡아 둔다. */
  payUntil: string;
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
  /** 취소한 금액 가운데 아직 돌려받지 못한 것. */
  refundingAmount: number;
  items: MyOrderItem[];
};

export type MyOrderItem = {
  inquirySeller?: { id: number; name: string } | null;
  /** 취소할 때 보내는 번호. */
  id: number;
  productId: number;
  name: string;
  /** 산 색과 크기. 나누지 않고 파는 상품이면 null. */
  optionName: string | null;
  imageUrl: string;
  unitPrice: number;
  /** 산 수. 취소해도 그대로다. */
  quantity: number;
  canceledQuantity: number;
  /** 전량 취소했거나 승인 기록이 없는 옛 주문이면 null이다. */
  shipping:
    | { status: "PREPARING"; carrier: null; trackingNumber: null }
    | { status: "SHIPPED"; carrier: string; trackingNumber: string }
    | null;
  /** 이 상품을 산 방송. 방송과 상관없이 샀으면 null. */
  broadcast: { id: number; title: string; hostNickname: string } | null;
};

/** 아직 취소하지 않은 수. */
export const leftOf = ({ quantity, canceledQuantity }: MyOrderItem) =>
  quantity - canceledQuantity;

/** 최근 주문부터 한 묶음. nextBefore를 다시 보내면 다음 묶음이고, 더 없으면 null이다. */
export function fetchMyOrders(
  buyerId: number,
  before: number | null,
  options: ReadMyOrdersOptions = {},
) {
  return readMyOrdersWithGuard(
    buyerId,
    {
      readToken: readCsrfCookie,
      ensureToken: async () =>
        (await csrfHeader())["X-XSRF-TOKEN"] || undefined,
      fetchMe,
      fetchPage: (signal) =>
        get<{ orders: MyOrder[]; nextBefore: number | null }>(
          before === null ? "/orders" : `/orders?before=${before}`,
          signal,
        ),
      createError: (code, message) => new ApiError(code, message),
    },
    options,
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
    { timeoutMs: PAYMENT_TIMEOUT_MS },
  );
}

/**
 * buyerId로 로그인해 있을 때만 주문하고 재고를 잡는다. 답에 payment가 있으면 결제해야 산 것이 된다. unitPrice는 화면에서 본 가격이고, 지금 가격과 다르면 주문되지 않는다. 같은 requestId로 다시 보내면 새로
 * 주문하지 않고 처음의 답이 온다.
 */
export async function placeOrder(
  buyerId: number,
  requestId: string,
  order: {
    items: {
      optionId: number;
      /** 어느 방송에서 샀는지. 이 번호가 있어야 리포트에 잡힌다. 방송과 상관없이 샀으면 null. */
      broadcastId: number | null;
      quantity: number;
      unitPrice: number;
    }[];
    /** 화면에서 본 받는 곳. 배포 전에 남긴 것을 다시 물을 때만 없다. */
    delivery?: Delivery;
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
