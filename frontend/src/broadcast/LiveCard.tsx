import type { MouseEvent } from "react";
import { Link } from "react-router";
import type { LiveBroadcast } from "../api/broadcasts";
import { Badges } from "../ui/Badges";
import { won } from "../ui/format";
import { FOCUS } from "../ui/parts";

/** 여러 방송을 늘어놓을 때의 방송 하나. 정사각인 상품 카드와 구별되게 영상처럼 가로로 길다. */
export function LiveCard({
  broadcast,
  isBig,
  onClick,
}: {
  broadcast: LiveBroadcast;
  /** 첫 화면의 큰 자리에 떠 있는 방송인가. */
  isBig?: boolean;
  onClick?: (event: MouseEvent) => void;
}) {
  const { id, title, hostNickname, product } = broadcast;
  return (
    <Link
      to={`/broadcasts/${id}`}
      onClick={onClick}
      aria-current={isBig || undefined}
      className={`group block rounded-lg ${FOCUS}`}
    >
      <span className="relative block aspect-video overflow-hidden rounded-lg bg-gray-100 group-aria-current:ring-3 group-aria-current:ring-brand-600">
        {product && (
          <img
            src={product.imageUrl}
            alt=""
            loading="lazy"
            className="size-full object-cover transition-transform duration-200 motion-safe:group-hover:scale-103"
          />
        )}
        <span className="absolute top-1.5 left-1.5">
          <Badges onAir />
        </span>
      </span>
      <b className="mt-2 line-clamp-2 text-body-14 font-bold break-keep wrap-anywhere">
        {title}
      </b>
      <span className="block truncate text-caption-13 text-gray-500">
        {hostNickname}
        {product && ` · ${won(product.price)}`}
      </span>
    </Link>
  );
}
