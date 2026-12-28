import type { ReactNode } from "react";
import { Link } from "react-router";
import { type CartItem, canOrder } from "../api/cart";
import { Badges } from "../ui/Badges";
import { comma, won } from "../ui/format";
import { MinusIcon, PlusIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";

const MAX_QUANTITY = 99;

type Props = {
  item: CartItem;
  chosen: boolean;
  /** 지금은 바꾸지 못한다. */
  locked: boolean;
  onChoose: (chosen: boolean) => void;
  onChange: (quantity: number) => void;
  onRemove: () => void;
};

/** 담은 것 하나. 고르고, 수량을 바꾸고, 뺀다. */
export function CartLine({
  item,
  chosen,
  locked,
  onChoose,
  onChange,
  onRemove,
}: Props) {
  const { name, price, stock, quantity } = item;
  return (
    <div className="flex">
      <label className="-ml-3 flex w-11 shrink-0 items-center justify-center">
        <input
          type="checkbox"
          aria-label={`${name} 고르기`}
          checked={chosen}
          disabled={locked || !canOrder(item)}
          onChange={(event) => onChoose(event.target.checked)}
          className={`size-5 accent-brand-600 ${FOCUS}`}
        />
      </label>
      <img
        src={item.imageUrl}
        alt=""
        className="size-20 shrink-0 rounded-lg bg-gray-100 object-cover"
      />
      <div className="ml-3 min-w-0 flex-1">
        <Link
          to={`/products/${item.productId}`}
          className={`line-clamp-2 text-body-15 wrap-anywhere hover:underline ${FOCUS}`}
        >
          {name}
        </Link>
        <div className="flex min-h-6 flex-wrap items-center gap-x-2">
          <b className="text-title-16 font-extrabold tabular-nums">
            {won(price)}
          </b>
          <Left item={item} />
        </div>
        <div className="mt-2 flex items-center justify-between">
          <div
            role="group"
            aria-label={`${name} 수량`}
            className="flex items-center rounded-lg border border-gray-300"
          >
            <Step
              label="하나 줄이기"
              disabled={locked || quantity === 1 || stock === 0}
              // 남은 것보다 많이 담겨 있으면 한 번에 살 수 있는 만큼으로 줄인다.
              onClick={() => onChange(Math.min(quantity - 1, stock))}
            >
              <MinusIcon className="size-4" />
            </Step>
            <span
              aria-live="polite"
              className="min-w-6 text-center text-body-15 tabular-nums"
            >
              {quantity}
            </span>
            <Step
              label="하나 늘리기"
              disabled={locked || quantity >= Math.min(stock, MAX_QUANTITY)}
              onClick={() => onChange(quantity + 1)}
            >
              <PlusIcon className="size-4" />
            </Step>
          </div>
          <button
            type="button"
            aria-label={`${name} 빼기`}
            disabled={locked}
            onClick={onRemove}
            className={`min-h-11 min-w-11 rounded-lg text-body-14 text-gray-500 underline hover:text-gray-900 disabled:text-gray-400 ${FOCUS}`}
          >
            빼기
          </button>
        </div>
      </div>
    </div>
  );
}

function Left({ item }: { item: CartItem }) {
  if (item.stock === 0) return <Badges soldOut />;
  if (!canOrder(item)) {
    return (
      <span className="text-body-14 font-bold text-danger tabular-nums">
        {comma(item.stock)}개만 남았어요
      </span>
    );
  }
  return (
    <span className="text-caption-13 text-gray-500 tabular-nums">
      {comma(item.stock)}개 남음
    </span>
  );
}

function Step({
  label,
  disabled,
  onClick,
  children,
}: {
  label: string;
  disabled: boolean;
  onClick: () => void;
  children: ReactNode;
}) {
  return (
    <button
      type="button"
      aria-label={label}
      disabled={disabled}
      onClick={onClick}
      className={`flex size-11 items-center justify-center rounded-lg hover:bg-gray-100 disabled:bg-transparent disabled:text-gray-400 ${FOCUS}`}
    >
      {children}
    </button>
  );
}
