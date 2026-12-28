import { Link } from "react-router";
import { type CartItem, canOrder } from "../api/cart";
import { Badges } from "../ui/Badges";
import { won } from "../ui/format";
import { Button, FOCUS } from "../ui/parts";
import { CartLine } from "./CartLine";

type Props = {
  broadcast: CartItem["broadcast"];
  /** 방송과 상관없는 것끼리 모았을 때의 제목. */
  otherwise: string;
  items: CartItem[];
  isChosen: (item: CartItem) => boolean;
  /** 주문을 보내는 중인가. */
  sending: boolean;
  /** 지금은 바꾸거나 사지 못한다. */
  locked: boolean;
  /** 칠한 버튼은 한 화면에 하나다. */
  isFirst: boolean;
  onChoose: (item: CartItem, chosen: boolean) => void;
  onChange: (item: CartItem, quantity: number) => void;
  onRemove: (item: CartItem) => void;
  onOrder: (items: CartItem[]) => void;
};

/** 한 번에 주문하는 묶음. 주문 하나에는 방송이 하나라, 같은 방송에서 담은 것끼리 모은다. */
export function CartGroup({
  broadcast,
  otherwise,
  items,
  isChosen,
  sending,
  locked,
  isFirst,
  onChoose,
  onChange,
  onRemove,
  onOrder,
}: Props) {
  const titleId = `cart-${broadcast?.id ?? "none"}`;
  const buying = items.filter(isChosen);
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
      <Button
        tone={isFirst ? "primary" : "plain"}
        disabled={locked || buying.length === 0}
        onClick={() => onOrder(buying)}
        className="mt-6 min-h-14 w-full tabular-nums"
      >
        {orderLabel(items, buying, sending)}
      </Button>
    </section>
  );
}

function orderLabel(items: CartItem[], buying: CartItem[], sending: boolean) {
  if (sending) return "주문하는 중";
  if (!items.some(canOrder)) {
    return items.some(({ stock }) => stock > 0)
      ? "수량을 줄이면 살 수 있어요"
      : "지금은 살 수 없어요";
  }
  if (buying.length === 0) return "주문할 상품을 골라 주세요";
  const total = buying.reduce(
    (sum, { price, quantity }) => sum + price * quantity,
    0,
  );
  return `${won(total)} 주문하기`;
}
