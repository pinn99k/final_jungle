import { NavLink } from "react-router";
import { CartIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import { useCart } from "./useCart";

/** 상단 바의 장바구니. 몇 가지를 담았는지 함께 보인다. */
export function CartLink() {
  const count = useCart().data?.items.length ?? 0;
  return (
    <NavLink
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
