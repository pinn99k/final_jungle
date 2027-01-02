import { useEffect, useLayoutEffect, useRef } from "react";
import type { ApiError } from "../api/client";
import { leftOf, type MyOrder } from "../api/orders";
import { koreanTime, won } from "../ui/format";
import { Button } from "../ui/parts";
import { useDoublePress } from "../ui/useDoublePress";
import { CancelChoice } from "./CancelChoice";
import { useCancelOrder } from "./useCancelOrder";

/** 주문에서 상품과 수량을 골라 취소한다. 되돌릴 수 없어 창에서 한 번 더 묻는다. 모두 취소하고 나면 취소한 때를 적는다. */
export function CancelButton({ order }: { order: MyOrder }) {
  const cancel = useCancelOrder(order);
  const { left, chosen, sending, unsure, status, problem } = cancel;
  const { changed, tooSoon } = useDoublePress();
  const dialog = useRef<HTMLDialogElement>(null);
  const result = useRef<HTMLParagraphElement>(null);

  // 답이 오거나 다른 창에서 먼저 취소하면 버튼의 금액이 바뀐다. 읽기 전에 눌리지 않게 한다.
  const leftOver = left.map((item) => [item.id, leftOf(item)]).join();
  useLayoutEffect(changed, [changed, status, leftOver]);

  // 답을 기다리다 다시 연 창도 닫는다. 두면 '취소하는 중'이 남은 것을 취소하는 버튼으로 바뀐다.
  useEffect(() => {
    if (status === "success") dialog.current?.close();
  }, [status]);

  // 창을 연 버튼이 없어지므로 초점을 결과로 옮긴다. 화면을 읽어 주는 프로그램도 이것을 읽는다.
  const nothingToCancel = left.length === 0;
  const opened = useRef(false);
  useEffect(() => {
    if (nothingToCancel && opened.current) result.current?.focus();
  }, [nothingToCancel]);

  const press = (act: () => void) => {
    if (!tooSoon()) act();
  };
  const open = () => {
    opened.current = true;
    changed();
    cancel.startOver();
    dialog.current?.showModal();
  };
  const amount = left.reduce(
    (sum, { id, unitPrice }) => sum + unitPrice * (chosen[id] ?? 0),
    0,
  );

  if (nothingToCancel) {
    return (
      <p
        ref={result}
        tabIndex={-1}
        className="text-body-14 text-gray-500 outline-none"
      >
        {order.canceledAmount === order.totalAmount && order.canceledAt
          ? koreanTime(order.canceledAt) + "에 취소했어요"
          : "이미 보낸 상품은 취소할 수 없어요."}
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
        // 닫은 뒤에 다른 창에서 취소한 것은 초점을 옮기지 않는다.
        onClose={() => (opened.current = false)}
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
            locked={sending || unsure}
            onChange={cancel.choose}
          />
          <div className="border-t border-gray-200 px-6 pt-4">
            <p className="text-body-14 break-keep text-gray-500">
              취소한 만큼 환불돼요. 다시 사려면 새로 주문해야 하고, 그사이
              품절될 수 있어요.
            </p>
            {problem && (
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
                onClick={() => press(cancel.send)}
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
      return "취소하지 않았어요. 먼저 발송했거나 취소한 상품이 있어요. 남은 상품을 다시 확인해 주세요.";
    default:
      return "취소됐는지 확인하지 못했어요. 다시 눌러도 한 번만 취소돼요.";
  }
}
