import { NavLink } from "react-router";
import { useMember } from "../auth/member";
import { CartIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import { useCart } from "./useCart";

/** 상단 바의 장바구니. 소비자면 몇 가지를 담았는지 함께 보인다. */
export function CartLink() {
  const member = useMember();
  if (member?.role === "BUYER") return <Mine buyerId={member.id} />;
  return <ToCart count={0} />;
}

function Mine({ buyerId }: { buyerId: number }) {
  return <ToCart count={useCart(buyerId).cart?.items.length ?? 0} />;
}

function ToCart({ count }: { count: number }) {
  return (
    <NavLink
      data-cart-target
      to="/cart"
      title="장바구니"
      aria-label={count > 0 ? `장바구니, ${count}가지 담음` : "장바구니"}
      className={`relative inline-flex size-11 items-center justify-center rounded-lg hover:bg-gray-100 ${FOCUS}`}
    >
      <CartIcon />
      {count > 0 && (
        <span className="absolute top-0.5 right-0 flex h-5 min-w-5 items-center justify-center rounded-full bg-gray-900 px-1 text-caption-12 font-bold text-white tabular-nums">
          {count}
        </span>
      )}
    </NavLink>
  );
}
