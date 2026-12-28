import { useMutation, useQueryClient } from "@tanstack/react-query";
import { type ReactNode, useState } from "react";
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

type Attempt = {
  /** 다시 보내도 한 번만 주문되게 하는 번호. */
  requestId: string;
  items: CartItem[];
};

/** 주문되지 않은 것을 아는 답. */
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
};

/** 장바구니에서 고른 것을 한 번에 사고 결과를 알린다. */
export function useCartOrder(setNews: (news: News | undefined) => void) {
  const client = useQueryClient();
  const buyerId = useMember()!.id;
  const fromHere = useFromHere();
  const { queryKey } = cartQuery;
  /** 보냈지만 주문됐는지 모르는 것. 알 때까지 이것만 같은 번호로 다시 묻는다. */
  const [unsure, setUnsure] = useState<Attempt>();

  const order = useMutation<Order, ApiError, Attempt>({
    ...CART_WORK,
    mutationFn: ({ requestId, items }) =>
      placeOrder(buyerId, requestId, {
        items: items.map(({ optionId, broadcast, quantity, price }) => ({
          optionId,
          broadcastId: broadcast?.id ?? null,
          quantity,
          unitPrice: price,
        })),
        fromCart: true,
      }),
    onSuccess: async (_, { items }) => {
      setUnsure(undefined);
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
    onError: async ({ code }, attempt) => {
      if (code in REFUSED) {
        setUnsure(undefined);
        // 바뀐 가격, 재고, 수량을 읽을 때까지 '주문하는 중'으로 둔다.
        await client.invalidateQueries({ queryKey });
      } else if (!isBlocked(code)) {
        // 지금 다시 읽으면 산 것이 사라져, 무엇을 확인하는 중인지 알 수 없다.
        setUnsure(attempt);
      }
    },
  });

  const send = (attempt: Attempt, again = false) => {
    setNews(undefined);
    order.mutate(attempt, {
      onSuccess: ({ totalAmount }) =>
        setNews({
          text: `${won(totalAmount)} 주문했어요`,
          action: (
            <Link to="/orders" className={BAR_ACTION}>
              내 주문 보기
            </Link>
          ),
        }),
      onError: ({ code }) =>
        setNews({
          text: REFUSED[code] ?? unknownOrBlocked(code, again),
          action: actionFor(code, attempt),
        }),
    });
  };
  const actionFor = (code: string, attempt: Attempt): ReactNode => {
    if (code in REFUSED || code === "FORBIDDEN") return undefined;
    if (code === "UNAUTHORIZED") {
      return (
        <Link to="/login" state={fromHere} className={BAR_ACTION}>
          로그인
        </Link>
      );
    }
    // 주문됐으면 그사이 장바구니에서 사라질 수 있다. 무엇을 눌렀는지는 이 버튼이 안다.
    return (
      <button
        type="button"
        onClick={() => send(attempt, true)}
        className={BAR_ACTION}
      >
        다시 시도하기
      </button>
    );
  };

  return {
    buy: (items: CartItem[]) => send({ requestId: crypto.randomUUID(), items }),
    sending: order.isPending,
    isUnsure: unsure !== undefined,
  };
}

/** 주문을 찾아보기 전에 막혔다. 앞서 보낸 것이 주문됐는지는 이 답으로 알 수 없다. */
const isBlocked = (code: string) =>
  code === "UNAUTHORIZED" || code === "FORBIDDEN";

function unknownOrBlocked(code: string, again: boolean) {
  const result = again ? "주문됐는지 확인하지 못했어요" : "보내지 않았어요";
  if (code === "UNAUTHORIZED") return `로그인이 풀려서 ${result}`;
  if (code === "FORBIDDEN") {
    return `다른 탭에서 계정이 바뀌어 ${result}. 화면을 새로 고쳐 주세요`;
  }
  return "주문됐는지 확인하지 못했어요. 다시 시도해도 주문은 한 번만 돼요";
}
