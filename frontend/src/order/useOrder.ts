import {
  type Mutation,
  useMutation,
  useMutationState,
  useQueryClient,
} from "@tanstack/react-query";
import { useState } from "react";
import type { Member } from "../api/auth";
import type { BroadcastProduct } from "../api/broadcasts";
import { placeOrder } from "../api/orders";
import { broadcastQuery } from "../api/queries";
import { useMember } from "../auth/member";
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
  | "ask"
  | "priceChanged"
  | "sending"
  /** 답을 못 받아 주문됐는지 모른다. */
  | "unknown"
  | "soldOut"
  /** 방송이 끝나고 5분이 지났다(#187). */
  | "closed"
  | "unavailable"
  | "done";

/** 서버가 같은 번호의 주문이 없는 것을 보고 나서 거절한 것. 주문이 남지 않았다. */
const REFUSED = ["OUT_OF_STOCK", "PRICE_CHANGED", "INVALID_STATE", "NOT_FOUND"];
/** 주문을 찾아보기 전에 막힌 것. 앞서 보낸 주문이 됐는지는 이 답으로 알 수 없다. */
const BLOCKED = ["UNAUTHORIZED", "FORBIDDEN", "VALIDATION_ERROR"];

const ORDER = { mutationKey: ["order"] };
const sentId = ({ state }: Mutation) =>
  (state.variables as Attempt | undefined)?.requestId;

/** 방송을 보면서 산다. 방송 화면이 한 번만 부른다. 그리는 일은 BuyButton과 OrderSheet가 한다. */
export function useOrder(
  broadcastId: number,
  products: BroadcastProduct[] | undefined,
) {
  const client = useQueryClient();
  const member = useMember();
  const query = broadcastQuery(broadcastId);
  /** 창에 열어 둔 것. 닫았으면 null이고, 아직 열거나 닫은 적이 없으면 undefined. */
  const [opened, setOpened] = useState<Attempt | null>();
  // 로그인하고 돌아왔거나, 답을 못 받고 새로 연 화면이면 이어서 산다.
  const attempt =
    opened === undefined && member
      ? keptAttempts(broadcastId, member.id).at(-1)
      : opened;

  const order = useMutation({
    ...ORDER,
    mutationFn: ({ requestId, optionId, price }: Attempt) =>
      placeOrder(requestId, {
        broadcastId,
        items: [{ optionId, quantity: 1, unitPrice: price }],
      }),
    // 기본값은 인터넷이 끊기면 실패를 알리지 않고 이어질 때까지 기다린다.
    networkMode: "always",
    onMutate: (sent) => {
      // 보내기 전에 남긴다. 보낸 뒤에 남기면 그 사이에 새로고침한 사람은 번호를 잃는다.
      keepAttempt(sent);
      setOpened(sent);
    },
    onSuccess: () => void client.invalidateQueries(query),
    onError: async ({ code }) => {
      // 바뀐 가격과 재고를 읽을 때까지 '주문하는 중'으로 둔다.
      if (REFUSED.includes(code)) await client.invalidateQueries(query);
    },
  });
  // 화면을 떠났다 돌아와도, 떠나기 전에 보낸 것이 아직 가는 중이면 안다.
  const onTheWay = useMutationState({
    filters: { ...ORDER, status: "pending" },
    select: sentId,
  });

  const kept = (productId: number) =>
    keptAttempts(broadcastId, member?.id ?? null).find(
      (attempt) => attempt.productId === productId,
    );
  const product = products?.find(({ id }) => id === attempt?.productId);
  const step =
    attempt &&
    product &&
    stepOf(attempt, product, member, {
      sending: order.isPending || onTheWay.includes(attempt.requestId),
      done: order.isSuccess,
      code: order.error?.code,
    });

  return {
    /** 구매 창에 보일 것. 닫혀 있으면 undefined. */
    sheet:
      attempt && product && step
        ? { step, product, seenPrice: attempt.price, ordered: order.data }
        : undefined,
    /** 답을 못 받은 주문이 있는가. 품절이어도 다시 물어볼 수 있어야 한다. */
    isUnknown: (productId: number) =>
      Boolean(member && kept(productId)?.buyerId),
    open: ({ id, price, options: [option] }: BroadcastProduct) => {
      order.reset();
      setOpened(
        kept(id) ?? {
          requestId: crypto.randomUUID(),
          broadcastId,
          productId: id,
          // 색과 크기를 만들기 전에는 상품마다 하나뿐이다.
          optionId: option.id,
          price,
          buyerId: null,
        },
      );
      // 남은 수량과 가격은 화면을 연 때의 것이다. 묻는 동안 지금 것으로 맞춘다.
      void client.invalidateQueries(query);
    },
    /** 창에 보이는 가격으로 산다. */
    confirm: () => {
      // order.isPending은 다시 그려야 바뀐다. 그 전에 한 번 더 누른 것도 막는다.
      if (!attempt || !product || !member) return;
      const sameOrder = (sent: Mutation) => sentId(sent) === attempt.requestId;
      if (client.isMutating({ ...ORDER, predicate: sameOrder })) return;
      order.mutate(
        {
          ...attempt,
          // 됐는지 모르는 주문은 처음 보낸 그대로 다시 보낸다.
          price: step === "unknown" ? attempt.price : product.price,
          buyerId: member.id,
        },
        {
          // 여기 적은 것은 화면을 떠나면 불리지 않는다. 결과를 보지 못한 사람은 돌아와서 같은 번호로 다시 물어야 한다.
          onSuccess: (_, sent) => dropAttempt(sent),
          onError: ({ code }, sent) => {
            if (REFUSED.includes(code)) {
              dropAttempt(sent);
              setOpened({ ...sent, buyerId: null });
            } else if (BLOCKED.includes(code)) {
              keepAttempt(attempt);
              setOpened(attempt);
            }
          },
        },
      );
    },
    /** 로그인하러 가기 직전에 부른다. */
    keep: () => attempt && keepAttempt(attempt),
    /** 가격이 바뀌었다는 답을 받고 새 가격을 읽지 못했을 때 다시 읽는다. 읽고 나면 앞의 답은 잊고 읽은 가격으로 묻는다. */
    reload: async () => {
      await client.refetchQueries(query);
      if (client.getQueryState(query.queryKey)?.status !== "success") return;
      // 읽는 사이에 창을 닫고 다른 것을 주문했으면, 잊을 답은 이미 없다. 새 주문의 답을 잊으면 안 된다.
      const last = client.getMutationCache().findAll(ORDER).at(-1);
      if (last?.state.submittedAt === order.submittedAt) order.reset();
    },
    close: () => {
      // 보내지 않은 것은 그만둔 것이다. 됐는지 모르는 것은 남긴다.
      if (attempt?.buyerId === null) dropAttempt(attempt);
      setOpened(null);
      order.reset();
    },
  };
}

function stepOf(
  attempt: Attempt,
  product: BroadcastProduct,
  member: Member | null | undefined,
  { sending, done, code }: { sending: boolean; done: boolean; code?: string },
): Step {
  if (sending) return "sending";
  if (done) return "done";
  const unknown = attempt.buyerId !== null;
  // 마지막 하나를 산 사람이 답을 못 받으면 재고가 0으로 보인다. 품절이라고 하면 못 산 줄 안다.
  if (!unknown && (code === "OUT_OF_STOCK" || isSoldOut(product))) {
    return "soldOut";
  }
  if (member === undefined) return "checking";
  if (member === null || code === "UNAUTHORIZED") return "login";
  if (member.role !== "BUYER" || code === "FORBIDDEN") return "notBuyer";
  if (unknown) return "unknown";
  if (code === "PRICE_CHANGED" || product.price !== attempt.price) {
    return "priceChanged";
  }
  if (code === "INVALID_STATE") return "closed";
  return code ? "unavailable" : "ask";
}

export const isSoldOut = ({ options }: BroadcastProduct) =>
  options.every(({ stock }) => stock === 0);
