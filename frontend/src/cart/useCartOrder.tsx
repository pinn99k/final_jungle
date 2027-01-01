import {
  type MutationState,
  useMutation,
  useMutationState,
  useQueryClient,
} from "@tanstack/react-query";
import { type ReactNode, useEffect, useEffectEvent, useState } from "react";
import { Link } from "react-router";
import type { Delivery } from "../api/addresses";
import type { Cart, CartItem } from "../api/cart";
import type { ApiError } from "../api/client";
import { type Order, placeOrder } from "../api/orders";
import { ADDRESSES_KEY, CART_KEY } from "../api/queries";
import { useMember } from "../auth/member";
import { useFromHere } from "../auth/useFromHere";
import { isLeftOpen } from "../payment/opened";
import { orderAndPay } from "../payment/pay";
import { BAR_ACTION } from "../ui/Bar";
import { won } from "../ui/format";
import {
  dropSent,
  isBlocked,
  isRefused,
  keepSent,
  keptSent,
  type Refused,
  type SentOrder,
  stateOf,
} from "./sentOrder";
import { CART_WORK } from "./useCart";
import type { News } from "./useCartEdit";

/** again은 주문됐는지 몰라서 다시 묻는 것인가다. */
type ToSend = SentOrder & { again: boolean };
type Sent = MutationState<Order, ApiError, ToSend>;

const ORDER = {
  ...CART_WORK,
  mutationKey: [...CART_WORK.mutationKey, "order"],
};

const REFUSED: Record<Refused, string> = {
  OUT_OF_STOCK: "주문하지 않았어요. 그사이 품절됐거나 남은 수량이 줄었어요",
  PRICE_CHANGED:
    "주문하지 않았어요. 가격이 바뀌었으니 확인하고 다시 눌러 주세요",
  CART_CHANGED: "주문하지 않았어요. 다른 창에서 장바구니가 바뀌었어요",
  ADDRESS_CHANGED:
    "주문하지 않았어요. 배송지가 바뀌었으니 받는 곳을 확인하고 다시 눌러 주세요",
  INVALID_STATE:
    "주문하지 않았어요. 방송이 끝나서, 다시 누르면 방송과 상관없이 주문돼요",
  ORDER_CANCELED: "내 주문에서 이미 취소한 주문이에요",
  PAYMENT_CANCELED: "주문하지 않았어요. 결제를 그만뒀어요",
  PAYMENT_FAILED: "주문하지 않았어요. 결제하지 못했어요",
  PAYMENT_UNAVAILABLE: "주문하지 않았어요. 지금은 결제할 수 없어요",
  NOT_FOUND: "주문하지 않았어요. 지금은 살 수 없는 상품이 있어요",
  VALIDATION_ERROR:
    "주문하지 않았어요. 한 번에 주문할 수 있는 금액이나 가짓수를 넘었어요",
};

/** 까닭이 여럿이라 서버가 적어 준 것을 보이는 답. */
const TOLD_BY_SERVER: Refused[] = ["PAYMENT_FAILED", "VALIDATION_ERROR"];

/** 장바구니에서 고른 것을 한 번에 주문하고 결제한 뒤 결과를 알린다. */
export function useCartOrder(setNews: (news: News | undefined) => void) {
  const client = useQueryClient();
  const buyerId = useMember()!.id;
  const fromHere = useFromHere();

  /** 토스 창이 떠 있으면 결제를 마쳐야 하는 때. */
  const [payUntil, setPayUntil] = useState<string | null>(null);

  const { mutate } = useMutation<Order, ApiError, ToSend>({
    ...ORDER,
    // 화면을 떠나 있는 동안에 온 답도 돌아와서 알린다.
    gcTime: Infinity,
    mutationFn: ({ requestId, items, delivery }) =>
      orderAndPay({
        buyerId,
        requestId,
        place: () =>
          placeOrder(buyerId, requestId, { items, delivery, fromCart: true }),
        onWindow: setPayUntil,
      }),
    onSuccess: async (_, { items }) => {
      await client.cancelQueries({ queryKey: CART_KEY });
      client.setQueriesData<Cart>(
        { queryKey: CART_KEY },
        (cart) =>
          cart && {
            items: cart.items.filter(
              ({ optionId }) =>
                !items.some((bought) => bought.optionId === optionId),
            ),
          },
      );
      // 바로 앞에서 되돌린 것의 답은 이 주문이 남아 있어 화면에 넣지 않았다. 지금 읽어 맞춘다.
      void client.invalidateQueries({ queryKey: CART_KEY });
    },
    onError: async ({ code }) => {
      // 바뀐 주소를 읽어 보인 다음에 다시 누를 수 있게 한다.
      if (code === "ADDRESS_CHANGED")
        await client.invalidateQueries({ queryKey: ADDRESSES_KEY });
      // 바뀐 가격, 재고, 수량을 읽을 때까지 '주문하는 중'으로 둔다. 주문됐는지 모를 때 읽으면 산 것이 사라져, 무엇을
      // 확인하는 중인지 알 수 없다.
      if (isRefused(code))
        await client.invalidateQueries({ queryKey: CART_KEY });
    },
  });

  // 답은 요청 번호로 찾는다. 이 화면을 떠났다 돌아와도, 떠나기 전에 보낸 것이 가는 중인지 어떤 답이 왔는지 안다.
  const sent = useMutationState({
    filters: { mutationKey: ORDER.mutationKey },
    select: ({ state }) => state as Sent,
  });
  /** 마지막으로 보낸 것. 답을 알 때까지 이것만 같은 번호로 다시 묻는다. */
  const [kept, setKept] = useState(() => keptSent(buyerId));
  const result =
    kept &&
    sent.findLast(({ variables }) => variables?.requestId === kept.requestId);
  const state =
    kept &&
    stateOf(
      result && {
        status: result.status,
        code: result.error?.code,
        again: result.variables?.again,
      },
    );

  const send = (order: SentOrder, again: boolean) => {
    setNews(undefined);
    // 보내기 전에 남긴다. 보낸 뒤에 남기면 그 사이에 새로 고친 사람은 번호를 잃는다.
    keepSent(order);
    mutate({ ...order, again });
    setKept(order);
  };

  // 결제하러 갔다가 결제하지 않고 뒤로 왔으면, 창을 닫은 것처럼 바로 정리한다.
  const resume = useEffectEvent(() => {
    if (kept && !result && isLeftOpen(kept.requestId))
      mutate({ ...kept, again: true });
  });
  useEffect(() => resume(), []);

  const actionFor = (code: string, order: SentOrder): ReactNode => {
    // 바꾼 것이 다른 창에서 한 주문일 수 있다.
    if (code === "CART_CHANGED") return ORDERS;
    if (isRefused(code) || code === "FORBIDDEN") return undefined;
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
        onClick={() => send(order, true)}
        className={BAR_ACTION}
      >
        다시 시도하기
      </button>
    );
  };

  const newsOf = (order: SentOrder): News => {
    if (result?.status === "success") {
      return {
        text: `${won(result.data!.totalAmount)} 결제했어요`,
        action: ORDERS,
      };
    }
    const { code = "", message = "" } = result?.error ?? {};
    return {
      text: isRefused(code)
        ? message && TOLD_BY_SERVER.includes(code)
          ? `주문하지 않았어요. ${message}`
          : REFUSED[code]
        : unknownOrBlocked(code, result?.variables?.again ?? false),
      action: actionFor(code, order),
    };
  };
  const tell = useEffectEvent(() => {
    if (!kept || state === "sending") return;
    setNews(newsOf(kept));
    // 알린 다음에 지운다. 보지 못하고 떠난 사람은 돌아와서 듣는다.
    if (state === "known") dropSent(kept);
  });
  useEffect(() => tell(), [kept, result]);

  return {
    buy: (items: CartItem[], delivery: Delivery) =>
      send(
        {
          requestId: crypto.randomUUID(),
          buyerId,
          delivery,
          items: items.map(({ optionId, broadcast, quantity, price }) => ({
            optionId,
            broadcastId: broadcast?.id ?? null,
            quantity,
            unitPrice: price,
          })),
        },
        false,
      ),
    payUntil,
    sending: state === "sending",
    paid: result?.status === "success",
    /** 보냈는데 아직 결과를 모르는 주문의 상품. 다시 물을 때도 이대로 보낸다. */
    sentItems: state !== "known" ? kept?.items : undefined,
    /** 보냈는데 아직 결과를 모르는 주문의 받는 곳. */
    sentDelivery: state !== "known" ? kept?.delivery : undefined,
    isUnsure: state === "unsure",
    /** 보내고 답을 기다리거나 모르는 것에 들었는가. 그런 주문이 없으면 undefined. */
    isAsked: (optionId: number) =>
      kept && state !== "known"
        ? kept.items.some((item) => item.optionId === optionId)
        : undefined,
  };
}

const ORDERS = (
  <Link to="/orders" className={BAR_ACTION}>
    내 주문 보기
  </Link>
);

function unknownOrBlocked(code: string, again: boolean) {
  if (!isBlocked(code)) {
    return "주문됐는지 확인하지 못했어요. 다시 시도해도 주문은 한 번만 돼요";
  }
  const result = again ? "주문됐는지 확인하지 못했어요" : "보내지 않았어요";
  return code === "UNAUTHORIZED"
    ? `로그인이 풀려서 ${result}`
    : `다른 탭에서 계정이 바뀌어 ${result}. 화면을 새로 고쳐 주세요`;
}
