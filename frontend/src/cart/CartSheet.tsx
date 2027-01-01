import { useLayoutEffect, useRef, useState } from "react";
import type { BroadcastProduct } from "../api/broadcasts";
import { StockLeft } from "../broadcast/StockLeft";
import { OptionPicker } from "../products/OptionPicker";
import {
  optionName,
  findOption,
  pickedAtFirst,
  unpicked,
} from "../products/optionChoice";
import { productName } from "../products/productCopy";
import {
  SHEET,
  SHEET_BODY,
  SHEET_SCROLL,
  SheetHeader,
} from "../products/SheetHeader";
import { won } from "../ui/format";
import { Button } from "../ui/parts";

type Props = {
  product: BroadcastProduct;
  /** 파는 기업. */
  seller: string;
  onPut: (optionId: number) => void;
  onClose: () => void;
};

/** 방송을 보면서 색과 크기를 골라 담는 창. 고를 것이 없는 상품은 이 창 없이 바로 담긴다. */
export function CartSheet({ product, seller, onPut, onClose }: Props) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [picked, setPicked] = useState(() => pickedAtFirst(product.options));
  const option = findOption(product.options, picked);
  const missing = unpicked(product.options, picked);

  useLayoutEffect(() => {
    const box = dialog.current;
    box?.showModal();
    // 닫고 나서 사라져야 초점이 '장바구니 담기'로 돌아간다.
    return () => box?.close();
  }, []);

  return (
    <dialog
      ref={dialog}
      aria-labelledby="cart-sheet"
      onClose={({ currentTarget }) => {
        if (!currentTarget.open) onClose();
      }}
      onClick={({ target, currentTarget }) => {
        if (target === currentTarget) onClose();
      }}
      className={`${SHEET} md:max-w-144`}
    >
      <div className={SHEET_BODY}>
        <SheetHeader
          id="cart-sheet"
          title="어떤 것을 담을까요?"
          onClose={onClose}
        />
        <section aria-label="상품" tabIndex={0} className={SHEET_SCROLL}>
          <div className="flex items-center gap-4">
            <img
              src={product.imageUrl}
              alt={product.name}
              className="size-22 shrink-0 rounded-xl bg-gray-50 object-contain"
            />
            <div className="min-w-0">
              <p className="text-title-16 font-extrabold break-keep wrap-anywhere">
                {productName(product.name, seller)}
              </p>
              <b className="mt-1 block text-heading-24 font-extrabold tabular-nums">
                {won(product.price)}
              </b>
              <StockLeft product={product} />
            </div>
          </div>
          <div className="mt-4 grid gap-3 border-t border-gray-200 pt-4">
            <OptionPicker
              options={product.options}
              picked={picked}
              onPick={setPicked}
            />
          </div>
        </section>
        <div className="shrink-0 border-t border-gray-200 px-4 pt-3 md:px-6">
          {/* 다 고르면 글만 비운다. 버튼이 손끝에서 움직이지 않는다. */}
          <p
            aria-live="polite"
            className="min-h-6 text-body-14 font-medium text-brand-600"
          >
            {missing
              ? `${missing} 고르면 담을 수 있어요.`
              : option && (
                  <span className="block truncate">
                    {optionName(option)} · {won(product.price)}
                  </span>
                )}
          </p>
          <Button
            disabled={!option?.stock}
            onClick={() => {
              if (!option) return;
              onPut(option.id);
              onClose();
            }}
            className="mt-2 min-h-12 w-full md:min-h-14"
          >
            {option?.stock === 0 ? "품절" : "장바구니 담기"}
          </Button>
        </div>
      </div>
    </dialog>
  );
}
