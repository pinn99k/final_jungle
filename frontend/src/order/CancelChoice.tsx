import { leftOf, type MyOrderItem } from "../api/orders";
import { withOption } from "../products/optionChoice";
import { comma, won } from "../ui/format";
import { FOCUS } from "../ui/parts";
import { QuantityStepper } from "../ui/QuantityStepper";

/** 주문 상품 번호마다 취소할 수. 고르지 않은 것은 없거나 0이다. */
export type Chosen = Record<number, number>;

type Props = {
  /** 아직 취소할 수 있는 것. */
  items: MyOrderItem[];
  chosen: Chosen;
  locked: boolean;
  onChange: (chosen: Chosen) => void;
};

/** 무엇을 몇 개 취소할지 고른다. 상품이 하나뿐이면 수량만 고른다. */
export function CancelChoice({ items, chosen, locked, onChange }: Props) {
  const several = items.length > 1;
  const all = items.every((item) => chosen[item.id] === leftOf(item));
  return (
    <div className="mt-3 min-h-0 overflow-y-auto overscroll-contain px-6 pb-4">
      {several && (
        <label className="-ml-3 flex min-h-11 w-fit items-center text-body-14">
          <Check
            checked={all}
            disabled={locked}
            onChange={(checked) =>
              onChange(
                checked
                  ? Object.fromEntries(
                      items.map((item) => [item.id, leftOf(item)]),
                    )
                  : {},
              )
            }
          />
          모두 고르기
        </label>
      )}
      <ul className="grid gap-4">
        {items.map((item) => {
          const { id, name, optionName, imageUrl, unitPrice } = item;
          const left = leftOf(item);
          const quantity = chosen[id] ?? 0;
          return (
            <li key={id}>
              <label
                className={`flex items-center ${several ? "-ml-3" : "gap-3"}`}
              >
                {several && (
                  <Check
                    checked={quantity > 0}
                    disabled={locked}
                    onChange={(checked) =>
                      onChange({ ...chosen, [id]: checked ? left : 0 })
                    }
                  />
                )}
                <img
                  src={imageUrl}
                  alt=""
                  className="size-14 shrink-0 rounded-lg bg-gray-100 object-cover"
                />
                <span className={`min-w-0 ${several ? "ml-3" : ""}`}>
                  <span className="line-clamp-2 text-body-15 wrap-anywhere">
                    {name}
                  </span>
                  {optionName && (
                    <span className="block text-body-14 wrap-anywhere">
                      {optionName}
                    </span>
                  )}
                  <span className="text-body-14 text-gray-500 tabular-nums">
                    {won(unitPrice)} · {comma(left)}개
                  </span>
                </span>
              </label>
              {left > 1 && (
                <div
                  className={`mt-2 flex items-center gap-3 ${several ? "ml-25" : "ml-17"}`}
                >
                  <QuantityStepper
                    label={`${withOption(name, optionName)} 취소할 수량`}
                    quantity={quantity || left}
                    max={left}
                    disabled={locked || quantity === 0}
                    onChange={(next) => onChange({ ...chosen, [id]: next })}
                  />
                  <span className="text-body-14 text-gray-500">
                    취소할 수량
                  </span>
                </div>
              )}
            </li>
          );
        })}
      </ul>
    </div>
  );
}

function Check({
  checked,
  disabled,
  onChange,
}: {
  checked: boolean;
  disabled: boolean;
  onChange: (checked: boolean) => void;
}) {
  return (
    <span className="flex size-11 shrink-0 items-center justify-center">
      <input
        type="checkbox"
        checked={checked}
        disabled={disabled}
        onChange={(event) => onChange(event.target.checked)}
        className={`size-5 accent-brand-600 ${FOCUS}`}
      />
    </span>
  );
}
