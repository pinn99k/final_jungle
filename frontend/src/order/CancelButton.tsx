import {
  type InfiniteData,
  type MutationState,
  useMutation,
  useMutationState,
  useQueryClient,
} from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import type { ApiError } from "../api/client";
import {
  cancelOrder,
  type fetchMyOrders,
  leftOf,
  type MyOrder,
} from "../api/orders";
import { myOrdersQuery } from "../api/queries";
import { useMember } from "../auth/member";
import { koreanTime, won } from "../ui/format";
import { Button } from "../ui/parts";
import { doublePressOver, useDoublePress } from "../ui/useDoublePress";
import { CancelChoice, type Chosen } from "./CancelChoice";

type Pages = InfiniteData<Awaited<ReturnType<typeof fetchMyOrders>>>;
type Attempt = {
  /** 다시 보내도 한 번만 취소되게 하는 번호. */
  requestId: string;
  items: { orderItemId: number; quantity: number }[];
};

type Try = MutationState<MyOrder, ApiError, Attempt>;

/** 이번에 보낸 것은 취소되지 않은 것을 아는 답. */
const REFUSED = [
  "UNAUTHORIZED",
  "FORBIDDEN",
  "NOT_FOUND",
  "INVALID_STATE",
  "VALIDATION_ERROR",
];

/** 주문에서 상품과 수량을 골라 취소한다. 되돌릴 수 없어 창에서 한 번 더 묻는다. 모두 취소하고 나면 취소한 때를 적는다. */
export function CancelButton({ order }: { order: MyOrder }) {
  const client = useQueryClient();
  const buyerId = useMember()!.id;
  const { changed, tooSoon } = useDoublePress();
  const dialog = useRef<HTMLDialogElement>(null);
  const result = useRef<HTMLParagraphElement>(null);
  const [picked, setPicked] = useState<Chosen>({});
  const { queryKey } = myOrdersQuery;

  // 답이 늦을 때 창을 닫거나 다른 화면에 다녀와도 보낸 것을 알게, 화면이 아니라 보낸 기록에서 읽는다.
  const mutationKey = ["cancelOrder", order.id];
  const tries = useMutationState({
    filters: { mutationKey },
    select: ({ state }) => state as Try,
  });
  const last = tries.at(-1);
  const sending = last?.status === "pending";
  /** 보냈지만 취소됐는지 모르는 것. 이것을 그대로 다시 물을 때까지 다른 것을 고르지 못한다. */
  const sent = sending ? last.variables : unanswered(tries);
  const unsure = !sending && !!sent;
  const doneCount = tries.filter(({ status }) => status === "success").length;
  useEffect(() => {
    if (doneCount > 0) dialog.current?.close();
  }, [doneCount]);

  const cancel = useMutation<MyOrder, ApiError, Attempt>({
    mutationKey,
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
    },
    onError: ({ code }) => {
      if (code === "INVALID_STATE") {
        // 다른 창에서 먼저 취소했다. 남은 것을 다시 읽어 새로 고르게 한다.
        setPicked({});
        void client.invalidateQueries({ queryKey });
      }
    },
  });

  const press = (act: () => void) => {
    if (!tooSoon()) act();
  };
  const chosen = sent ? chosenIn(sent) : picked;
  const left = order.items.filter((item) => leftOf(item) > 0);
  const items = left.filter(({ id }) => chosen[id] > 0);
  const amount = items.reduce(
    (sum, { id, unitPrice }) => sum + unitPrice * chosen[id],
    0,
  );

  const open = () => {
    changed();
    if (!sent) {
      cancel.reset();
      // 하나뿐이면 고를 것이 없다. 여럿이면 다 취소하려던 것이 아닐 수 있어 비워 둔다.
      setPicked(left.length === 1 ? { [left[0].id]: leftOf(left[0]) } : {});
    }
    dialog.current?.showModal();
  };
  const send = () =>
    cancel.mutate(
      sent ?? {
        requestId: crypto.randomUUID(),
        items: items.map(({ id }) => ({
          orderItemId: id,
          quantity: chosen[id],
        })),
      },
    );

  // 창을 연 버튼이 없어지므로 초점을 결과로 옮긴다. 화면을 읽어 주는 프로그램도 이것을 읽는다.
  const { isIdle } = cancel;
  const problem = unsure ? last?.error : cancel.error;
  const allCanceled = left.length === 0;
  useEffect(() => {
    if (allCanceled && !isIdle) result.current?.focus();
  }, [allCanceled, isIdle]);

  if (allCanceled) {
    return (
      <p
        ref={result}
        tabIndex={-1}
        className="text-body-14 text-gray-500 outline-none"
      >
        {order.canceledAt && koreanTime(order.canceledAt)}에 취소했어요
      </p>
    );
  }
  return (
    <>
      <Button
        tone="plain"
        aria-label={`${koreanTime(order.orderedAt)} 주문 취소`}
        onClick={open}
      >
        주문 취소
      </Button>
      <dialog
        ref={dialog}
        aria-labelledby={`cancel-${order.id}`}
        onClick={({ target, currentTarget }) =>
          target === currentTarget && press(() => currentTarget.close())
        }
        className="mt-auto max-h-none w-full max-w-none rounded-t-xl bg-white text-gray-900 shadow-float backdrop:bg-black/45 md:m-auto md:max-w-120 md:rounded-xl"
      >
        <div className="flex max-h-[85dvh] flex-col pt-6 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <h2
            id={`cancel-${order.id}`}
            className="px-6 text-heading-20 font-bold break-keep"
          >
            무엇을 취소할까요?
          </h2>
          <CancelChoice
            items={left}
            chosen={chosen}
            locked={!!sent}
            onChange={setPicked}
          />
          <div className="border-t border-gray-200 px-6 pt-4">
            <p className="text-body-14 break-keep text-gray-500">
              다시 사려면 새로 주문해야 하고, 그사이 품절될 수 있어요.
            </p>
            {problem && !sending && (
              <p
                role="alert"
                className="mt-2 text-body-14 break-keep text-danger"
              >
                {failure(problem, unsure)}
              </p>
            )}
            <div className="mt-4 flex gap-2">
              <Button
                tone="plain"
                className="min-h-14 grow basis-0"
                onClick={() => press(() => dialog.current?.close())}
              >
                닫기
              </Button>
              <Button
                tone="danger"
                disabled={sending || (!unsure && amount === 0)}
                className="min-h-14 grow-2 basis-0 px-3! break-keep tabular-nums"
                onClick={() => press(send)}
              >
                {label(sending, unsure, amount)}
              </Button>
            </div>
          </div>
        </div>
      </dialog>
    </>
  );
}

/** 답을 모르는 채 남은 것. 다시 물어 답을 들었거나 거절된 까닭을 알면 없다. */
function unanswered(tries: Try[]) {
  let sent: Attempt | undefined;
  for (const { status, error, variables } of tries) {
    if (status === "success" || error?.code === "INVALID_STATE") {
      sent = undefined;
    } else if (error && !REFUSED.includes(error.code)) {
      sent = variables;
    }
  }
  return sent;
}

const chosenIn = ({ items }: Attempt): Chosen =>
  Object.fromEntries(
    items.map(({ orderItemId, quantity }) => [orderItemId, quantity]),
  );

function label(sending: boolean, unsure: boolean, amount: number) {
  if (sending) return "취소하는 중";
  if (unsure) return "다시 시도하기";
  return amount === 0 ? "상품을 골라 주세요" : `${won(amount)} 취소하기`;
}

function failure({ code }: ApiError, unsure: boolean) {
  switch (code) {
    case "UNAUTHORIZED":
      return unsure
        ? "로그인이 풀려서 취소됐는지 확인하지 못했어요. 다시 로그인해 주세요."
        : "취소하지 않았어요. 로그인이 풀렸으니 다시 로그인해 주세요.";
    case "FORBIDDEN":
    case "NOT_FOUND":
      return unsure
        ? "다른 탭에서 계정이 바뀌어 취소됐는지 확인하지 못했어요. 화면을 새로 고쳐 주세요."
        : "취소하지 않았어요. 다른 탭에서 계정이 바뀌었으니 화면을 새로 고쳐 주세요.";
    case "INVALID_STATE":
      return "취소하지 않았어요. 다른 창에서 먼저 취소한 것이 있으니 다시 골라 주세요.";
    default:
      return "취소됐는지 확인하지 못했어요. 다시 눌러도 한 번만 취소돼요.";
  }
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
