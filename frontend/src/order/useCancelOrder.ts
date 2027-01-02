import {
  type InfiniteData,
  type MutationState,
  useMutation,
  useMutationState,
  useQueryClient,
} from "@tanstack/react-query";
import { useState } from "react";
import type { ApiError } from "../api/client";
import {
  cancelOrder,
  type fetchMyOrders,
  leftOf,
  type MyOrder,
} from "../api/orders";
import { myOrdersQuery } from "../api/queries";
import { useMember } from "../auth/member";
import { doublePressOver } from "../ui/useDoublePress";
import type { Chosen } from "./CancelChoice";

type Pages = InfiniteData<Awaited<ReturnType<typeof fetchMyOrders>>>;
type Attempt = {
  /** 다시 보내도 한 번만 취소되게 하는 번호. */
  requestId: string;
  items: { orderItemId: number; quantity: number }[];
};
type Sent = MutationState<MyOrder, ApiError, Attempt>;

/** 이번에 보낸 것은 취소되지 않은 것을 아는 답. */
const REFUSED = [
  "UNAUTHORIZED",
  "FORBIDDEN",
  "NOT_FOUND",
  "INVALID_STATE",
  "VALIDATION_ERROR",
];

/** 주문에서 취소할 것을 고르고 보낸다. 답을 알 때까지는 보낸 것을 그대로 보이고, 그대로만 다시 보낸다. */
export function useCancelOrder(order: MyOrder) {
  const client = useQueryClient();
  const buyerId = useMember()!.id;
  const [picked, setPicked] = useState<Chosen>({});
  const { queryKey } = myOrdersQuery(buyerId);
  const mutationKey = ["cancelOrder", order.id];

  const cancel = useMutation<MyOrder, ApiError, Attempt>({
    mutationKey,
    // 화면을 떠나 있는 동안에도 잊지 않는다.
    gcTime: Infinity,
    mutationFn: async ({ requestId, items }) => {
      const [canceled] = await Promise.all([
        cancelOrder(buyerId, order.id, requestId, items),
        // 창이 바로 사라지면 두 번째 누름이 그 자리에 있던 다른 주문에 닿는다.
        doublePressOver(),
      ]);
      return canceled;
    },
    // 기본값은 인터넷이 끊기면 실패를 알리지 않고 이어질 때까지 기다린다.
    networkMode: "always",
    onSuccess: async (canceled) => {
      // 취소하기 전에 물은 답이 늦게 와서 취소하지 않은 모양으로 되돌리지 않게 한다.
      await client.cancelQueries({ queryKey });
      client.setQueryData<Pages>(queryKey, (pages) =>
        withOrder(pages, canceled),
      );
      // 떠났다 돌아와 처음 읽던 중이면 위에서 멈춘 채로 남는다. 다시 읽는다.
      if (!client.getQueryData(queryKey)) {
        void client.invalidateQueries({ queryKey });
      }
    },
    onError: ({ code }) => {
      if (code === "INVALID_STATE") {
        // 다른 창에서 먼저 취소했다. 남은 것을 다시 읽어 새로 고르게 한다.
        setPicked({});
        void client.invalidateQueries({ queryKey });
      }
    },
  });

  // 답이 늦을 때 창을 닫거나 화면을 떠났다 와도 알게, 부품이 아니라 보낸 기록에서 읽는다. 잊으면 새 번호로 또 취소한다.
  const sent = useMutationState({
    filters: { mutationKey },
    select: ({ state }) => state as Sent,
  });
  const last = sent.at(-1);
  const sending = last?.status === "pending";
  /** 답을 모르는 것. */
  const waiting = sending ? last.variables : unanswered(sent);
  const unsure = !sending && !!waiting;

  const left = order.items.filter(
    (item) => leftOf(item) > 0 && item.shipping?.status !== "SHIPPED",
  );
  const chosen: Chosen = Object.fromEntries(
    waiting
      ? waiting.items.map((item) => [item.orderItemId, item.quantity])
      : left.map((item) => {
          // 하나뿐이면 고를 것이 없다. 여럿이면 다 취소하려던 것이 아닐 수 있어 비워 둔다.
          const quantity =
            picked[item.id] || (left.length === 1 ? leftOf(item) : 0);
          // 다른 창에서 먼저 취소했으면 남은 만큼으로 줄인다.
          return [item.id, Math.min(quantity, leftOf(item))];
        }),
  );

  return {
    left,
    chosen,
    choose: setPicked,
    sending,
    unsure,
    status: last?.status,
    /** 이번에 창을 연 뒤에 들은 거절이나, 답을 모르게 된 까닭. */
    problem: sending ? null : unsure ? last!.error : cancel.error,
    /** 창을 열 때 부른다. 답을 모르는 것이 있으면 그대로 둔다. */
    startOver: () => {
      if (waiting) return;
      cancel.reset();
      setPicked({});
    },
    send: () =>
      cancel.mutate(
        waiting ?? {
          requestId: crypto.randomUUID(),
          items: left
            .filter(({ id }) => chosen[id] > 0)
            .map(({ id }) => ({ orderItemId: id, quantity: chosen[id] })),
        },
      ),
  };
}

/** 취소됐는지 모르는 채 남은 것. 다시 보내 답을 들으면 없다. */
function unanswered(sent: Sent[]) {
  let waiting: Attempt | undefined;
  for (const { status, error, variables } of sent) {
    if (status === "success" || error?.code === "INVALID_STATE") {
      waiting = undefined;
    } else if (error && !REFUSED.includes(error.code)) {
      waiting = variables;
    }
  }
  return waiting;
}

function withOrder(pages: Pages | undefined, changed: MyOrder) {
  return (
    pages && {
      ...pages,
      pages: pages.pages.map((page) => ({
        ...page,
        orders: page.orders.map((order) =>
          order.id === changed.id ? changed : order,
        ),
      })),
    }
  );
}
