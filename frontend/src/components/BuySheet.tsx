import { Minus, Plus } from "lucide-react";
import { Dialog } from "radix-ui";
import { useState } from "react";
import { Link } from "react-router";
import { isSample } from "../api/isSample";
import type { Product } from "../api/products";
import { Button } from "./Button";
import { Price } from "./Price";
import { won } from "./won";

type Props = {
  product: Product;
  /** 남은 수량. 딜이 아니면 null이고 개수를 막지 않는다. */
  remaining?: number | null;
  disabled?: boolean;
  onPaid?: () => void;
};

// 모바일은 아래에서, PC는 가운데에서 열린다. 방송을 떠나지 않고 사게 하려고 창으로 띄운다.
export function BuySheet({
  product,
  remaining = null,
  disabled = false,
  onPaid,
}: Props) {
  const [open, setOpen] = useState(false);
  const [quantity, setQuantity] = useState(1);
  const [paid, setPaid] = useState(false);

  function changeOpen(next: boolean) {
    setOpen(next);
    if (next) {
      setQuantity(1);
      setPaid(false);
    } else if (paid) {
      // 완료 안내를 다 본 뒤에 뒤쪽 화면을 '구매함'으로 바꾼다.
      onPaid?.();
    }
  }

  return (
    <Dialog.Root open={open} onOpenChange={changeOpen}>
      <Dialog.Trigger asChild>
        <Button disabled={disabled || remaining === 0} className="shrink-0">
          {remaining === 0 ? "품절" : "바로 구매"}
        </Button>
      </Dialog.Trigger>
      <Dialog.Portal>
        <Dialog.Overlay className="fixed inset-0 bg-black/50" />
        <Dialog.Content className="fixed inset-x-0 bottom-0 flex flex-col gap-4 bg-white p-6 text-gray-900 lg:inset-auto lg:top-1/2 lg:left-1/2 lg:w-[480px] lg:-translate-1/2">
          <Dialog.Title className="text-xl font-bold">
            {paid ? "구매했어요" : "바로 구매"}
          </Dialog.Title>
          <Dialog.Description>
            {product.name}
            {paid && ` ${quantity}개, ${won(product.price * quantity)}`}
          </Dialog.Description>
          {paid ? (
            <div className="grid grid-cols-2 gap-2">
              <Dialog.Close asChild>
                <Button variant="secondary">닫기</Button>
              </Dialog.Close>
              <Link
                to="/orders/1"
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
              <Button disabled={!isSample} onClick={() => setPaid(true)}>
                {isSample ? "모의 결제" : "모의 결제 (준비 중)"}
              </Button>
            </>
          )}
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  );
}
