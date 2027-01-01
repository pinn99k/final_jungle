import { ChangeSignal } from "../ui/ChangeSignal";
import { LongName } from "../products/LongName";

import { type CartItem, canOrder } from "../api/cart";
import { withOption } from "../products/optionChoice";
import { Badges } from "../ui/Badges";
import { comma, won } from "../ui/format";
import { FOCUS } from "../ui/parts";
import { QuantityStepper } from "../ui/QuantityStepper";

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
  const { name, optionName, price, stock, quantity } = item;
  const label = withOption(name, optionName);
  return (
    <div className="flex">
      <label className="-ml-3 flex w-11 shrink-0 items-center justify-center">
        <input
          type="checkbox"
          aria-label={`${label} 고르기`}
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
        <LongName
          to={`/products/${item.productId}`}
          text={name}
          className="text-body-15 wrap-anywhere"
        />
        {optionName && (
          <p className="text-body-14 wrap-anywhere text-gray-500">
            {optionName}
          </p>
        )}
        <div className="flex min-h-6 flex-wrap items-center gap-x-2">
          <b className="text-title-16 font-extrabold tabular-nums">
            <ChangeSignal value={price}>{won(price)}</ChangeSignal>
          </b>
          <Left item={item} />
        </div>
        <div className="mt-2 flex items-center justify-between">
          <QuantityStepper
            label={`${label} 수량`}
            quantity={quantity}
            max={Math.min(stock, MAX_QUANTITY)}
            disabled={locked}
            onChange={onChange}
          />
          <button
            type="button"
            aria-label={`${label} 빼기`}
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
