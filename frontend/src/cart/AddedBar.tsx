import { Link } from "react-router";
import type { ApiError } from "../api/client";
import { useMember } from "../auth/member";
import { useFromHere } from "../auth/useFromHere";
import { BAR_ACTION, Bar } from "../ui/Bar";
import type { useAddToCart } from "./useAddToCart";

type Props = {
  added: ReturnType<typeof useAddToCart>;
  /** 보던 방송이 끊기지 않게 장바구니를 새 창으로 연다. */
  newTab?: boolean;
  className?: string;
};

/** 담은 결과. 담기 전에는 아무것도 없다. */
export function AddedBar({ added, newTab = false, className }: Props) {
  const { name, quantity, error } = added;
  const fromHere = useFromHere();
  const member = useMember();
  /** 손님이 아닌 줄 이미 아는 계정이면 계정이 바뀐 것이 아니다. */
  const notBuyer = !!member && member.role !== "BUYER";
  if (!error && quantity === undefined) return null;

  if (error?.code === "UNAUTHORIZED") {
    return (
      <Bar
        className={className}
        action={
          <Link to="/login" state={fromHere} className={BAR_ACTION}>
            로그인
          </Link>
        }
      >
        로그인하면 담을 수 있어요
      </Bar>
    );
  }
  return (
    <Bar
      className={className}
      action={
        (!error || error.code === "CART_FULL") && (
          <Link
            to="/cart"
            data-cart-target={newTab || undefined}
            target={newTab ? "_blank" : undefined}
            className={BAR_ACTION}
          >
            장바구니 보기
          </Link>
        )
      }
    >
      {error
        ? failure(error, notBuyer)
        : added.existing
          ? `이미 장바구니에 있어요 · ${name} ${quantity}개`
          : `장바구니에 담았어요 · ${name} ${quantity}개`}
    </Bar>
  );
}

function failure({ code }: ApiError, notBuyer: boolean) {
  switch (code) {
    case "FORBIDDEN":
      return notBuyer
        ? "소비자 계정으로만 담을 수 있어요"
        : "다른 탭에서 계정이 바뀌어 담지 않았어요. 화면을 새로 고쳐 주세요";
    case "CART_FULL":
      return "20가지까지 담을 수 있어요. 몇 개 빼고 다시 담아 주세요";
    case "NOT_FOUND":
      return "지금은 담을 수 없는 상품이에요";
    default:
      return "담지 못했어요. 다시 눌러 주세요";
  }
}
