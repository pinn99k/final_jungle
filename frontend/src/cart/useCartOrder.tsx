import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useRef } from "react";
import { Link } from "react-router";
import type { CartItem } from "../api/cart";
import type { ApiError } from "../api/client";
import { type Order, placeOrder } from "../api/orders";
import { cartQuery } from "../api/queries";
import { useMember } from "../auth/member";
import { useFromHere } from "../auth/useFromHere";
import { BAR_ACTION } from "../ui/Bar";
import { won } from "../ui/format";
import { CART_WORK } from "./useCart";
import type { News } from "./useCartEdit";

/** 주문되지 않은 것을 아는 답. 나머지는 답만 못 받았고 주문은 됐을 수 있다. */
const REFUSED: Record<string, string> = {
  OUT_OF_STOCK: "주문하지 않았어요. 그사이 품절됐거나 남은 수량이 줄었어요",
  PRICE_CHANGED:
    "주문하지 않았어요. 가격이 바뀌었으니 확인하고 다시 눌러 주세요",
  CART_CHANGED: "주문하지 않았어요. 다른 창에서 장바구니가 바뀌었어요",
  INVALID_STATE:
    "주문하지 않았어요. 방송이 끝나서, 다시 누르면 방송과 상관없이 주문돼요",
  ORDER_CANCELED: "내 주문에서 이미 취소한 주문이에요",
  NOT_FOUND: "주문하지 않았어요. 지금은 살 수 없는 상품이 있어요",
  VALIDATION_ERROR:
    "주문하지 않았어요. 한 번에 주문할 수 있는 금액이나 가짓수를 넘었어요",
  UNAUTHORIZED: "로그인이 풀려서 보내지 않았어요",
  FORBIDDEN:
    "다른 탭에서 계정이 바뀌어 보내지 않았어요. 화면을 새로 고쳐 주세요",
};

/**
 * 장바구니에서 고른 것을 사고 결과를 알린다. 한 번에 주문하는 것은 모두 같은 방송에서 담은 것이다. 방송이 끝나 묶음이 바뀌면
 * 누른 것을 onRegrouped로 알린다.
 */
export function useCartOrder(
  setNews: (news: News | undefined) => void,
  onRegrouped: (items: CartItem[]) => void,
) {
  const { send, sending, isUnknown } = useSend(useMember()!.id);
  const fromHere = useFromHere();

  const buy = (items: CartItem[]) => {
    setNews(undefined);
    send(items, {
      onSuccess: ({ totalAmount }) =>
        setNews({
          text: `${won(totalAmount)} 주문했어요`,
          action: (
            <Link to="/orders" className={BAR_ACTION}>
              내 주문 보기
            </Link>
          ),
        }),
      onError: ({ code }) => {
        if (code === "INVALID_STATE") onRegrouped(items);
        if (code === "UNAUTHORIZED") {
          setNews({
            text: REFUSED[code],
            action: (
              <Link to="/login" state={fromHere} className={BAR_ACTION}>
                로그인
              </Link>
            ),
          });
        } else if (code in REFUSED) {
          setNews({ text: REFUSED[code] });
        } else {
          // 주문됐으면 그사이 장바구니에서 사라질 수 있다. 무엇을 눌렀는지는 이 버튼이 안다.
          setNews({
            text: "주문됐는지 확인하지 못했어요. 다시 시도해도 주문은 한 번만 돼요",
            action: (
              <button
                type="button"
                onClick={() => buy(items)}
                className={BAR_ACTION}
              >
                다시 시도하기
              </button>
            ),
          });
        }
      },
    });
  };
  return { buy, sending, isUnknown };
}

function useSend(buyerId: number) {
  const client = useQueryClient();
  const { queryKey } = cartQuery;
  /** 보낸 주문의 요청 번호. 답을 못 받고 같은 것을 다시 누르면 같은 번호로 보내, 이미 됐으면 그 답을 받는다. */
  const requestIds = useRef(new Map<string, string>());

  const order = useMutation<Order, ApiError, CartItem[]>({
    ...CART_WORK,
    mutationFn: async (items) => {
      const order = {
        broadcastId: items[0].broadcast?.id ?? null,
        items: items.map(({ optionId, quantity, price }) => ({
          optionId,
          quantity,
          unitPrice: price,
        })),
        fromCart: true,
      };
      const key = JSON.stringify(order);
      const requestId = requestIds.current.get(key) ?? crypto.randomUUID();
      requestIds.current.set(key, requestId);
      const ordered = await placeOrder(buyerId, requestId, order);
      // 같은 것을 또 담아 사면 새 주문이다.
      requestIds.current.delete(key);
      return ordered;
    },
    onSuccess: async (_, items) => {
      await client.cancelQueries({ queryKey });
      client.setQueryData(
        queryKey,
        (cart) =>
          cart && {
            items: cart.items.filter(
              ({ optionId }) =>
                !items.some((bought) => bought.optionId === optionId),
            ),
          },
      );
      // 바로 앞에서 되돌린 것의 답은 이 주문이 남아 있어 화면에 넣지 않았다. 지금 읽어 맞춘다.
      void client.invalidateQueries({ queryKey });
    },
    onError: async ({ code }) => {
      // 바뀐 가격, 재고, 수량을 읽을 때까지 '주문하는 중'으로 둔다. 주문됐는지 모를 때 읽으면 산 묶음이 사라져, 무엇을 확인하는 중인지
      // 알 수 없다.
      if (code in REFUSED) await client.invalidateQueries({ queryKey });
    },
  });
  return {
    send: order.mutate,
    sending: order.isPending,
    /** 보냈지만 주문됐는지 모른다. */
    isUnknown: order.error !== null && !(order.error.code in REFUSED),
  };
}
