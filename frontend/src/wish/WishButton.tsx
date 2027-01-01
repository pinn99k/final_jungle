import { useQueryClient } from "@tanstack/react-query";
import { ApiError } from "../api/client";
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

function buttonClass(
  variant: Props["variant"],
  wished: boolean,
  className: string,
) {
  const style =
    variant === "card"
      ? `inline-flex min-h-11 min-w-11 items-center justify-center rounded-full border border-gray-200/90 bg-white/90 shadow-sm hover:bg-white motion-safe:transition-colors ${wished ? "text-signal" : "text-gray-900 hover:text-signal"}`
      : `inline-flex min-h-12 min-w-12 shrink-0 items-center justify-center rounded-xl border bg-white motion-safe:transition-colors lg:min-h-14 lg:min-w-14 ${wished ? "border-signal text-signal hover:bg-gray-50" : "border-gray-300 text-gray-900 hover:bg-gray-100"}`;
  return `${style} ${FOCUS} ${className}`;
}

/** 상품 찜 토글 버튼. 비소비자에게는 숨기고 옵저버도 만들지 않는다. */
export function WishButton(props: Props) {
  const member = useMember();

  if (member === undefined || (member !== null && member.role !== "BUYER")) {
    return null;
  }
  if (member === null) {
    return <GuestWishButton {...props} />;
  }
  return <BuyerWishButton {...props} />;
}

function GuestWishButton({ productName, variant, className = "" }: Props) {
  const client = useQueryClient();
  return (
    <button
      type="button"
      aria-pressed={false}
      aria-label={`${productName} 찜하기`}
      title="찜하기"
      onClick={() => setWishNotice(client, { kind: "login" })}
      className={buttonClass(variant, false, className)}
    >
      <HeartIcon className="size-5" />
    </button>
  );
}

function BuyerWishButton({
  productId,
  productName,
  variant,
  fallbackWished = false,
  onWishSettled,
  className = "",
}: Props) {
  const client = useQueryClient();
  const { isWished, lost } = useWishIds();
  const { mutate } = useToggleWish();

  const wished = isWished(productId, fallbackWished);
  const label = wished ? `${productName} 찜 해제` : `${productName} 찜하기`;

  const handleClick = () => {
    // 다른 탭에서 로그아웃됐거나 계정이 바뀐 상태에서는 서버로 요청을 보내지 않고 안내만 띄운다.
    if (lost === "UNAUTHORIZED") {
      setWishNotice(client, { kind: "login" });
      return;
    }
    if (lost === "FORBIDDEN") {
      setWishNotice(client, {
        kind: "error",
        error: new ApiError("FORBIDDEN", "로그인한 계정이 바뀌었어요."),
      });
      return;
    }
    const next = !wished;
    mutate({
      productId,
      wish: next,
      onSucceeded: onWishSettled ? () => onWishSettled(next) : undefined,
    });
  };

  return (
    <button
      type="button"
      aria-pressed={wished}
      aria-label={label}
      title={wished ? "찜 해제" : "찜하기"}
      onClick={handleClick}
      className={buttonClass(variant, wished, className)}
    >
      {wished ? (
        <HeartFilledIcon className="size-5" />
      ) : (
        <HeartIcon className="size-5" />
      )}
    </button>
  );
}
