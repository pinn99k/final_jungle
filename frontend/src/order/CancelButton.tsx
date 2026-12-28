import {
  type InfiniteData,
  useMutation,
  useQueryClient,
} from "@tanstack/react-query";
import { useEffect, useRef } from "react";
import type { ApiError } from "../api/client";
import { cancelOrder, type fetchMyOrders, type MyOrder } from "../api/orders";
import { myOrdersQuery } from "../api/queries";
import { useMember } from "../auth/member";
import { koreanTime, won } from "../ui/format";
import { Button } from "../ui/parts";
import { doublePressOver, useDoublePress } from "../ui/useDoublePress";

/** 취소하지 않은 것을 아는 답. */
const BLOCKED = ["UNAUTHORIZED", "FORBIDDEN", "NOT_FOUND"];

type Pages = InfiniteData<Awaited<ReturnType<typeof fetchMyOrders>>>;

/** 주문 취소. 되돌릴 수 없어 한 번 더 묻는다. 취소하고 나면 취소한 때를 적는다. */
export function CancelButton({ order }: { order: MyOrder }) {
  const client = useQueryClient();
  const buyerId = useMember()!.id;
  const { changed, tooSoon } = useDoublePress();
  const dialog = useRef<HTMLDialogElement>(null);
  const result = useRef<HTMLParagraphElement>(null);
  const { queryKey } = myOrdersQuery;
  const cancel = useMutation({
    mutationFn: async () => {
      const [canceled] = await Promise.all([
        cancelOrder(buyerId, order.id),
        // 창이 바로 사라지면 두 번째 누름이 그 자리에 있던 다른 주문에 닿는다.
        doublePressOver(),
      ]);
      return canceled;
    },
    // 기본값은 인터넷이 끊기면 실패를 알리지 않고 이어질 때까지 기다린다.
    networkMode: "always",
    onSuccess: async (canceled) => {
      // 취소하기 전에 물은 답이 늦게 와서 '주문 완료'로 되돌리지 않게 한다.
      await client.cancelQueries({ queryKey });
      client.setQueryData<Pages>(queryKey, (pages) =>
        withOrder(pages, canceled),
      );
    },
    // 답만 못 받고 취소됐을 수 있다. 다시 읽어 맞춘다.
    onError: ({ code }) => {
      if (!BLOCKED.includes(code)) void client.invalidateQueries({ queryKey });
    },
  });

  const press = (act: () => void) => {
    if (!tooSoon()) act();
  };

  // 창을 연 버튼이 없어지므로 초점을 결과로 옮긴다. 화면을 읽어 주는 프로그램도 이것을 읽는다.
  const { isIdle } = cancel;
  const isCanceled = order.canceledAt !== null;
  useEffect(() => {
    if (isCanceled && !isIdle) result.current?.focus();
  }, [isCanceled, isIdle]);

  if (order.canceledAt) {
    return (
      <p
        ref={result}
        tabIndex={-1}
        className="text-body-14 text-gray-500 outline-none"
      >
        {koreanTime(order.canceledAt)}에 취소했어요
      </p>
    );
  }
  return (
    <>
      <Button
        tone="plain"
        aria-label={`${koreanTime(order.orderedAt)} 주문 취소`}
        onClick={() => {
          changed();
          dialog.current?.showModal();
        }}
      >
        주문 취소
      </Button>
      <dialog
        ref={dialog}
        aria-labelledby={`cancel-${order.id}`}
        onClick={({ target, currentTarget }) =>
          target === currentTarget && press(() => currentTarget.close())
        }
        className="mt-auto w-full max-w-none rounded-t-xl bg-white text-gray-900 shadow-float backdrop:bg-black/45 md:m-auto md:max-w-120 md:rounded-xl"
      >
        <div className="p-6 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <h2
            id={`cancel-${order.id}`}
            className="text-heading-20 font-bold break-keep"
          >
            이 주문을 취소할까요?
          </h2>
          <p className="mt-2 text-body-14 break-keep">
            상품 {order.items.length}가지, {won(order.totalAmount)}이{" "}
            {order.items.length > 1 && "모두 "}취소돼요. 다시 사려면 새로
            주문해야 하고, 그사이 품절될 수 있어요.
          </p>
          {cancel.error && !cancel.isPending && (
            <p
              role="alert"
              className="mt-3 text-body-14 break-keep text-danger"
            >
              {failure(cancel.error)}
            </p>
          )}
          <div className="mt-6 flex gap-2">
            <Button
              tone="plain"
              className="min-h-14 grow basis-0"
              onClick={() => press(() => dialog.current?.close())}
            >
              닫기
            </Button>
            <Button
              tone="danger"
              disabled={cancel.isPending}
              className="min-h-14 grow-2 basis-0"
              onClick={() => press(() => cancel.mutate())}
            >
              {cancel.isPending ? "취소하는 중" : "주문 취소하기"}
            </Button>
          </div>
        </div>
      </dialog>
    </>
  );
}

function failure({ code }: ApiError) {
  switch (code) {
    case "UNAUTHORIZED":
      return "취소하지 않았어요. 로그인이 풀렸으니 다시 로그인해 주세요.";
    case "FORBIDDEN":
    case "NOT_FOUND":
      return "취소하지 않았어요. 다른 탭에서 계정이 바뀌었으니 화면을 새로 고쳐 주세요.";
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
