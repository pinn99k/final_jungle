import { Check, Minus, Plus } from "lucide-react";
import { Dialog } from "radix-ui";
import { useState } from "react";
import { Link } from "react-router";
import { isSample } from "../api/isSample";
import { type NewOrder, useCreateOrder } from "../api/orders";
import type { Product } from "../api/products";
import { Button } from "./Button";
import { Price } from "./Price";
import { won } from "./won";

type Props = {
  product: Product;
  /** 남은 수량. 딜이 아니면 null이고 개수를 막지 않는다. */
  remaining?: number | null;
  /** 방송에서 살 때만 넘긴다. */
  broadcast?: NewOrder["broadcast"];
  purchased?: boolean;
  disabled?: boolean;
};

// 모바일은 아래에서, PC는 가운데에서 열린다. 방송을 떠나지 않고 사게 하려고 창으로 띄운다.
export function BuySheet({
  product,
  remaining = null,
  broadcast,
  purchased = false,
  disabled = false,
}: Props) {
  const [open, setOpen] = useState(false);
  const [quantity, setQuantity] = useState(1);
  const { mutate, data: order, isPending, error, reset } = useCreateOrder();

  function changeOpen(next: boolean) {
    setOpen(next);
    if (next) {
      setQuantity(1);
      reset();
    }
  }

  return (
    <Dialog.Root open={open} onOpenChange={changeOpen}>
      {/* 산 뒤에도 완료 안내가 떠 있어야 하므로 창은 두고 버튼만 바꾼다. */}
      {purchased ? (
        <p className="flex shrink-0 items-center gap-1 font-bold text-success">
          <Check size={20} aria-hidden /> 구매함
        </p>
      ) : (
        <Dialog.Trigger asChild>
          <Button disabled={disabled || remaining === 0} className="shrink-0">
            {remaining === 0 ? "품절" : "바로 구매"}
          </Button>
        </Dialog.Trigger>
      )}
      <Dialog.Portal>
        <Dialog.Overlay className="fixed inset-0 bg-black/50" />
        <Dialog.Content className="fixed inset-x-0 bottom-0 flex flex-col gap-4 bg-white p-6 text-gray-900 lg:inset-auto lg:top-1/2 lg:left-1/2 lg:w-[480px] lg:-translate-1/2">
          <Dialog.Title className="text-xl font-bold">
            {order ? "구매했어요" : "바로 구매"}
          </Dialog.Title>
          <Dialog.Description>
            {product.name}
            {order &&
              ` ${order.quantity}개, ${won(product.price * order.quantity)}`}
          </Dialog.Description>
          {order ? (
            <div className="grid grid-cols-2 gap-2">
              <Dialog.Close asChild>
                <Button variant="secondary">닫기</Button>
              </Dialog.Close>
              <Link
                to={`/orders/${order.id}`}
                className="flex min-h-11 items-center justify-center bg-brand-600 px-5 text-[15px] font-bold text-white"
              >
                주문 상세 보기
              </Link>
            </div>
          ) : (
            <>
              <Price product={product} />
              <div className="flex items-center justify-between border-t border-gray-200 pt-4">
                <p className="font-medium">수량</p>
                <div className="flex items-center border border-gray-200">
                  <button
                    type="button"
                    aria-label="수량 줄이기"
                    disabled={quantity === 1}
                    onClick={() => setQuantity(quantity - 1)}
                    className="flex size-11 items-center justify-center disabled:opacity-40"
                  >
                    <Minus size={16} strokeWidth={1.5} aria-hidden />
                  </button>
                  <output className="w-10 text-center font-bold tabular-nums">
                    {quantity}
                  </output>
                  <button
                    type="button"
                    aria-label="수량 늘리기"
                    disabled={quantity === remaining}
                    onClick={() => setQuantity(quantity + 1)}
                    className="flex size-11 items-center justify-center disabled:opacity-40"
                  >
                    <Plus size={16} strokeWidth={1.5} aria-hidden />
                  </button>
                </div>
              </div>
              <p className="flex items-baseline justify-between border-t border-gray-200 pt-4">
                총 결제 금액
                <b className="text-xl tabular-nums">
                  {won(product.price * quantity)}
                </b>
              </p>
              {/* 주문 API(#97)를 붙이기 전에는 예시 실행에서만 눌린다. */}
              {error && (
                <p role="alert" className="text-sm text-danger">
                  {error.message}
                </p>
              )}
              <Button
                disabled={!isSample || isPending}
                onClick={() => mutate({ product, quantity, broadcast })}
              >
                {isSample ? "모의 결제" : "모의 결제 (준비 중)"}
              </Button>
            </>
          )}
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  );
}
