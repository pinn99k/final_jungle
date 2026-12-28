import { Link } from "react-router";
import type { CartItem } from "../api/cart";
import { Badges } from "../ui/Badges";
import { FOCUS } from "../ui/parts";
import { CartLine } from "./CartLine";

type Props = {
  broadcast: CartItem["broadcast"];
  /** 방송과 상관없는 것끼리 모았을 때의 제목. */
  otherwise: string;
  items: CartItem[];
  isChosen: (item: CartItem) => boolean;
  /** 지금은 바꾸지 못한다. */
  locked: boolean;
  onChoose: (item: CartItem, chosen: boolean) => void;
  onChange: (item: CartItem, quantity: number) => void;
  onRemove: (item: CartItem) => void;
};

/** 같은 방송에서 담은 것끼리 모은다. */
export function CartGroup({
  broadcast,
  otherwise,
  items,
  isChosen,
  locked,
  onChoose,
  onChange,
  onRemove,
}: Props) {
  const titleId = `cart-${broadcast?.id ?? "none"}`;
  return (
    <section aria-labelledby={titleId} className="py-6 first:pt-0">
      <div className="mb-4 flex items-center gap-2">
        <h2
          id={titleId}
          className="min-w-0 text-title-16 font-bold wrap-anywhere"
        >
          {broadcast ? (
            <Link
              to={`/broadcasts/${broadcast.id}`}
              className={`hover:underline ${FOCUS}`}
            >
              {broadcast.title}
            </Link>
          ) : (
            otherwise
          )}
        </h2>
        <Badges onAir={broadcast?.onAir} />
      </div>
      <ul className="grid gap-6">
        {items.map((item) => (
          <li key={item.optionId}>
            <CartLine
              item={item}
              chosen={isChosen(item)}
              locked={locked}
              onChoose={(chosen) => onChoose(item, chosen)}
              onChange={(quantity) => onChange(item, quantity)}
              onRemove={() => onRemove(item)}
            />
          </li>
        ))}
      </ul>
    </section>
  );
}
