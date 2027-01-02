import {
  type Mutation,
  type MutationState,
  useMutation,
  useMutationState,
  useQueryClient,
} from "@tanstack/react-query";
import { useEffect, useEffectEvent, useState } from "react";
import type { Delivery } from "../api/addresses";
import type { Member } from "../api/auth";
import type { BroadcastProduct } from "../api/broadcasts";
import type { ApiError } from "../api/client";
import { type Order, placeOrder } from "../api/orders";
import { ADDRESSES_KEY, broadcastQuery } from "../api/queries";
import { useMember } from "../auth/member";
import { isLeftOpen } from "../payment/opened";
import { orderAndPay, UNPAID } from "../payment/pay";
import {
  type Attempt,
  dropAttempt,
  keepAttempt,
  keptAttempts,
} from "./attempts";

/** 구매 창의 단계. 창은 이것만 보고 문구와 버튼을 고른다. */
export type Step =
  | "checking"
  | "login"
  | "notBuyer"
  /** 화면을 연 뒤에 다른 탭에서 로그인한 사람이 바뀌었다. */
  | "memberChanged"
  /** 색과 크기를 아직 고르지 않았다. */
  | "choose"
  | "ask"
  | "priceChanged"
  | "sending"
  /** 답을 못 받아 주문됐는지 모른다. */
  | "unknown"
  | "soldOut"
  /** 고른 색과 크기만 품절이다. 다른 것을 고를 수 있다. */
  | "optionSoldOut"
  /** 방송이 끝나고 5분이 지났다(#187). */
  | "closed"
  | "unavailable"
  /** 결제하지 않고 창을 닫았거나 결제가 거절됐다. */
  | "unpaid"
  /** 서버가 지금 결제를 받지 못한다. */
  | "cannotPay"
  /** 화면에서 본 배송지를 그사이 고쳤거나 지웠다. */
  | "addressChanged"
  /** 같은 번호의 주문이 다른 받는 곳으로 이미 갔다. 같은 것을 두 창에서 보냈다. */
  | "already"
  /** 답을 못 받은 사이에 내 주문에서 취소했다. */
  | "canceled"
  | "done";

/** 서버가 같은 번호의 주문이 없거나 취소된 것을 보고 나서 거절한 것. 산 것이 없다. */
const REFUSED = [
  "OUT_OF_STOCK",
  "PRICE_CHANGED",
  "INVALID_STATE",
  "NOT_FOUND",
  "ORDER_CANCELED",
  "ADDRESS_CHANGED",
  "PAYMENT_UNAVAILABLE",
  ...UNPAID,
];
/** 이 번호의 주문이 이미 있다는 답. 산 것이 없는 것이 아니니 REFUSED에 넣지 않는다. */
const ALREADY = "IDEMPOTENCY_KEY_REUSED";
/** 주문을 찾아보기 전에 막힌 것. 앞서 보낸 주문이 됐는지는 이 답으로 알 수 없다. */
const BLOCKED = ["UNAUTHORIZED", "FORBIDDEN", "VALIDATION_ERROR"];

const ORDER = { mutationKey: ["order"] };
type ToSend = Attempt & { buyerId: number; optionId: number };
type Sent = MutationState<Order, ApiError, ToSend>;

/** 방송을 보면서 산다. 방송 화면이 한 번만 부른다. 그리는 일은 BuyButton과 OrderSheet가 한다. */
export function useOrder(
  broadcastId: number,
  products: BroadcastProduct[] | undefined,
  /** 마지막으로 다시 읽은 것이 실패해, products가 옛것일 수 있는가. */
  readFailed: boolean,
) {
  const client = useQueryClient();
  const member = useMember();
  const query = broadcastQuery(broadcastId);
  // 결과는 요청 번호로 찾는다. 화면을 떠났다 돌아와도, 떠나기 전에 보낸 것이 가는 중인지 어떤 답이 왔는지 안다.
  const sent = useMutationState({
    filters: ORDER,
    select: ({ state }) => state as Sent,
  });
  const resultOf = ({ requestId }: Attempt) =>
    sent.findLast(({ variables }) => variables?.requestId === requestId);

  /** 화면을 다시 그리기 전에도 안다. */
  const isSending = ({ requestId }: Attempt) =>
    client.isMutating({
      ...ORDER,
      predicate: ({ state }: Mutation) =>
        (state as Sent).variables?.requestId === requestId,
    }) > 0;

  const kept = keptAttempts(broadcastId, member?.id ?? null);
  /** 보냈는데 됐는지 답을 듣지 못한 이 사람의 주문. */
  const unanswered = (productId: number) =>
    kept.find(
      (attempt) =>
        attempt.productId === productId &&
        attempt.buyerId !== null &&
        !isAnswered(resultOf(attempt)),
    );

  /** 창에 열어 둔 것. 닫았으면 null이고, 누구인지 몰라 이어서 살 것을 아직 찾지 않았으면 undefined. */
  const [opened, setOpened] = useState<Attempt | null>();
  // 로그인하고 돌아왔거나, 답을 못 받고 새로 연 화면이면 이어서 산다.
  if (opened === undefined && member) setOpened(kept.at(-1) ?? null);
  // 누구인지 알기 전에 새로 골랐어도, 답을 못 들은 주문이 있으면 그것부터 묻는다. 새 번호로 보내면 두 번 산다.
  const attempt =
    (opened?.buyerId === null && unanswered(opened.productId)) || opened;

  const result = attempt ? resultOf(attempt) : undefined;
  /** 이미 보냈고, 주문됐는지 아직 모른다. 살 것을 바꾸면 안 된다. */
  const asked = !!attempt && attempt.buyerId !== null && !isAnswered(result);
  const product = products?.find(({ id }) => id === attempt?.productId);
  const step =
    attempt &&
    product &&
    stepOf(attempt, product, member, {
      sending: result?.status === "pending",
      done: result?.status === "success",
      code: result?.error?.code,
      readFailed,
    });

  /** 토스 창이 떠 있으면 결제를 마쳐야 하는 때. 열린 dialog는 늘 맨 위에 그려져 토스 창을 가리므로 그동안 구매 창을 치운다. */
  const [payUntil, setPayUntil] = useState<string | null>(null);

  /** 구매 창에서 고른 배송지. 토스 창이 떠 있는 동안 창이 없어졌다 다시 생겨도 남는다. */
  const [chosen, setChosen] = useState<Delivery>();

  // 결과를 보여 준 다음에 지운다. 보지 못하고 떠난 사람은 돌아와서 같은 번호로 다시 물어야 두 번 사지 않는다.
  const told = step && isAnswered(result) ? attempt : undefined;
  useEffect(() => {
    if (told) dropAttempt(told);
  }, [told]);

  const { mutate } = useMutation({
    ...ORDER,
    mutationFn: ({ buyerId, requestId, optionId, price, delivery }: ToSend) =>
      orderAndPay({
        buyerId,
        requestId,
        place: () =>
          placeOrder(buyerId, requestId, {
            items: [{ optionId, broadcastId, quantity: 1, unitPrice: price }],
            delivery,
          }),
        onWindow: setPayUntil,
      }),
    // 기본값은 인터넷이 끊기면 실패를 알리지 않고 이어질 때까지 기다린다.
    networkMode: "always",
    // 기본값은 화면을 떠나고 5분 뒤에 답을 잊는다.
    gcTime: Infinity,
    onMutate: (sending) => {
      // 보내기 전에 남긴다. 보낸 뒤에 남기면 그 사이에 새로고침한 사람은 번호를 잃는다.
      keepAttempt(sending);
      setOpened(sending);
    },
    onSuccess: () => void client.invalidateQueries(query),
    onError: async ({ code }) => {
      if (code === "ADDRESS_CHANGED")
        await client.invalidateQueries({ queryKey: ADDRESSES_KEY });
      // 바뀐 가격과 재고를 읽을 때까지 '주문하는 중'으로 둔다.
      if (REFUSED.includes(code)) await client.invalidateQueries(query);
    },
  });

  // 결제하러 갔다가 결제하지 않고 뒤로 왔으면, 창을 닫은 것처럼 바로 정리한다.
  const leftOpen =
    attempt?.buyerId === member?.id && step === "unknown"
      ? attempt?.requestId
      : undefined;
  const resume = useEffectEvent(() => {
    if (!attempt?.buyerId || attempt.optionId === null) return;
    const { buyerId, optionId } = attempt;
    if (isLeftOpen(attempt.requestId))
      mutate({ ...attempt, buyerId, optionId });
  });
  useEffect(() => {
    if (leftOpen) resume();
  }, [leftOpen]);

  return {
    /** 구매 창에 보일 것. 닫혀 있거나 토스 창이 떠 있으면 undefined. */
    sheet:
      attempt && product && step && !payUntil
        ? {
            step,
            product,
            optionId: attempt.optionId,
            asked,
            seenPrice: attempt.price,
            chosen: chosen ?? attempt.delivery,
            sentDelivery: attempt.delivery,
            ordered: result?.data,
            problem: result?.error?.message,
          }
        : undefined,
    payUntil,
    /** 답을 못 받은 주문이 있는가. 품절이어도 다시 물어볼 수 있어야 한다. */
    isUnknown: (productId: number) => unanswered(productId) !== undefined,
    chooseAddress: setChosen,
    open: ({ id, price, options }: BroadcastProduct) => {
      setChosen(undefined);
      setOpened({
        requestId: crypto.randomUUID(),
        broadcastId,
        productId: id,
        optionId: options.length === 1 ? options[0].id : null,
        price,
        buyerId: null,
      });
      // 남은 수량과 가격은 화면을 연 때의 것이다. 묻는 동안 지금 것으로 맞춘다.
      void client.invalidateQueries(query);
    },
    /**
     * 색과 크기를 고른다. 거절된 답이 새로 고른 것에 이어지지 않게 번호도 새로 만든다. 로그인이 풀렸다는 답은 무엇을 골라도
     * 같으니 번호를 그대로 둔다.
     */
    choose: (optionId: number | null) => {
      // 방금 보낸 것의 답을 창에서 보지 못하면 안 된 줄 알고 또 산다.
      if (!attempt || asked || isSending(attempt)) return;
      setOpened({
        ...attempt,
        requestId:
          result?.error?.code === "UNAUTHORIZED"
            ? attempt.requestId
            : crypto.randomUUID(),
        optionId,
        buyerId: null,
      });
    },
    /** 창에 보이는 가격과 받는 곳으로 산다. */
    confirm: (seen?: Delivery) => {
      if (!attempt || !product || !member) return;
      const { optionId } = attempt;
      if (optionId === null) return;
      // 됐는지 모르는 주문은 처음 보낸 받는 곳 그대로 보낸다.
      const delivery = step === "unknown" ? attempt.delivery : seen;
      if (step !== "unknown" && !delivery) return;
      // step은 다시 그려야 바뀐다. 그 전에 한 번 더 누른 것도 막는다.
      if (isSending(attempt)) return;
      // 결제하지 않은 주문은 끝났다. 같은 번호로 보내면 끝났다는 답만 온다.
      const beforeSend = UNPAID.includes(result?.error?.code ?? "")
        ? { ...attempt, requestId: crypto.randomUUID(), buyerId: null }
        : attempt;
      mutate(
        {
          ...beforeSend,
          // 됐는지 모르는 주문은 처음 보낸 그대로 다시 보낸다.
          price: step === "unknown" ? attempt.price : product.price,
          delivery,
          optionId,
          buyerId: member.id,
        },
        {
          onError: ({ code }) => {
            if (!BLOCKED.includes(code)) return;
            // 배포 전에 남긴 것은 받는 곳이 없다. 서버는 앞 주문을 먼저 찾아본 뒤에 받는 곳을 달라고 하므로, 산 것이 없다.
            const old =
              code === "VALIDATION_ERROR" &&
              beforeSend.buyerId !== null &&
              !beforeSend.delivery;
            const back = old
              ? {
                  ...beforeSend,
                  requestId: crypto.randomUUID(),
                  buyerId: null,
                }
              : beforeSend;
            // 보내기 전으로 되돌린다. 처음 보낸 것이면 주문되지 않은 것을 안다.
            if (old) dropAttempt(beforeSend);
            keepAttempt(back);
            setOpened(back);
          },
        },
      );
    },
    /**
     * 로그인하거나 임시 계정을 시작하러 가기 직전에 부른다. 안 된 것을 아는 주문은 보낸 사람과 번호를 지워 남긴다. 그대로 두면 새 임시 계정에서 이어지지
     * 않는다.
     */
    keep: () =>
      attempt &&
      keepAttempt(
        asked || attempt.buyerId === null
          ? attempt
          : { ...attempt, requestId: crypto.randomUUID(), buyerId: null },
      ),
    /** 가격이 바뀌었다는 답을 받고 새 가격을 읽지 못했을 때 다시 읽는다. */
    reload: () => client.refetchQueries(query),
    close: () => {
      // 보내지 않은 것은 그만둔 것이다. 됐는지 모르는 것은 남긴다.
      if (attempt?.buyerId === null) dropAttempt(attempt);
      setOpened(null);
    },
  };
}

/** 주문됐는지 안 됐는지 확실히 아는가. */
function isAnswered(result: Sent | undefined) {
  if (result?.status === "error") {
    const code = result.error?.code ?? "";
    return code === ALREADY || REFUSED.includes(code);
  }
  return result?.status === "success";
}

function stepOf(
  attempt: Attempt,
  product: BroadcastProduct,
  member: Member | null | undefined,
  {
    sending,
    done,
    code = "",
    readFailed,
  }: { sending: boolean; done: boolean; code?: string; readFailed: boolean },
): Step {
  if (sending) return "sending";
  if (done) return "done";
  if (code === "ORDER_CANCELED") return "canceled";
  if (code === ALREADY) return "already";
  const chosen = product.options.find(({ id }) => id === attempt.optionId);
  const unknown = attempt.buyerId !== null && !REFUSED.includes(code);
  // 마지막 하나를 산 사람이 답을 못 받으면 재고가 0으로 보인다. 품절이라고 하면 못 산 줄 안다.
  const isGone = code === "OUT_OF_STOCK" || chosen?.stock === 0;
  if (!unknown && (isGone || isSoldOut(product))) {
    return isSoldOut(product) || product.options.length === 1
      ? "soldOut"
      : "optionSoldOut";
  }
  if (member === undefined) return "checking";
  if (member === null || code === "UNAUTHORIZED") return "login";
  if (member.role !== "BUYER") return "notBuyer";
  if (code === "FORBIDDEN") return "memberChanged";
  if (unknown) return "unknown";
  if (!chosen) return "choose";
  // 바뀌었다는 답을 받고 다시 읽지 못했으면 화면의 가격은 옛것이다.
  if (
    product.price !== attempt.price ||
    (code === "PRICE_CHANGED" && readFailed)
  ) {
    return "priceChanged";
  }
  // 바뀌었던 가격이 그사이 돌아왔으면 처음처럼 묻는다.
  if (code === "PRICE_CHANGED") return "ask";
  if (code === "INVALID_STATE") return "closed";
  if (code === "ADDRESS_CHANGED") return "addressChanged";
  if (UNPAID.includes(code)) return "unpaid";
  if (code === "PAYMENT_UNAVAILABLE") return "cannotPay";
  return code ? "unavailable" : "ask";
}

export const isSoldOut = ({ options }: BroadcastProduct) =>
  options.every(({ stock }) => stock === 0);
