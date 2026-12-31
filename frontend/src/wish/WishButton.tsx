import { useQueryClient } from "@tanstack/react-query";
import { useMember } from "../auth/member";
import { HeartFilledIcon, HeartIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";
import { setWishNotice, useToggleWish, useWishIds } from "./useWish";

type Props = {
  productId: number;
  productName: string;
  /** 카드 사진 위 오버레이인지, 상품 상세 버튼 옆인지. */
  variant: "card" | "detail";
  /** 찜 목록처럼 이미 찜한 상품임을 아는 화면에서 초기 로딩 동안 쓰는 기본값. */
  fallbackWished?: boolean;
  /** 서버 반영이 성공했을 때 호출한다. */
  onWishSettled?: (wished: boolean) => void;
  className?: string;
};

/** 상품 찜 토글 버튼. 비소비자에게는 숨기고, 비로그인에게는 로그인 안내 바를 띄운다. */
export function WishButton({
  productId,
  productName,
  variant,
  fallbackWished = false,
  onWishSettled,
  className = "",
}: Props) {
  const member = useMember();
  const client = useQueryClient();
  const { isWished } = useWishIds();
  const { mutate } = useToggleWish();

  // 소비자와 비로그인에게만 보인다. 기업·쇼호스트·운영자에게는 숨긴다.
  if (member === undefined || (member !== null && member.role !== "BUYER")) {
    return null;
  }

  const wished = member !== null && isWished(productId, fallbackWished);
  const label = wished ? `${productName} 찜 해제` : `${productName} 찜하기`;

  const handleClick = () => {
    if (member === null) {
      setWishNotice(client, { kind: "login" });
      return;
    }
    const next = !wished;
    mutate(
      { productId, wish: next },
      { onSuccess: () => onWishSettled?.(next) },
    );
  };

  const style =
    variant === "card"
      ? `inline-flex min-h-11 min-w-11 items-center justify-center rounded-full border border-gray-200/90 bg-white/90 shadow-sm hover:bg-white motion-safe:transition-colors ${wished ? "text-signal" : "text-gray-900 hover:text-signal"}`
      : `inline-flex min-h-12 min-w-12 shrink-0 items-center justify-center rounded-xl border bg-white motion-safe:transition-colors lg:min-h-14 lg:min-w-14 ${wished ? "border-signal text-signal hover:bg-gray-50" : "border-gray-300 text-gray-900 hover:bg-gray-100"}`;

  return (
    <button
      type="button"
      aria-pressed={wished}
      aria-label={label}
      title={wished ? "찜 해제" : "찜하기"}
      onClick={handleClick}
      className={`${style} ${FOCUS} ${className}`}
    >
      {wished ? (
        <HeartFilledIcon className="size-5" />
      ) : (
        <HeartIcon className="size-5" />
      )}
    </button>
  );
}
