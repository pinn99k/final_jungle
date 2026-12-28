import type { MouseEvent } from "react";
import { Link } from "react-router";
import type { LiveBroadcast } from "../api/broadcasts";
import { Badges } from "../ui/Badges";
import { won } from "../ui/format";
import { FOCUS } from "../ui/parts";
import { tileOf } from "./tile";

type Props = {
  broadcast: LiveBroadcast;
  onClick?: (event: MouseEvent) => void;
};

/** 여러 방송을 늘어놓을 때의 방송 하나. 정사각인 상품 카드와 모양으로 구별되게 영상처럼 가로로 길다. */
export function LiveCard({ broadcast, onClick }: Props) {
  const { id, title, hostNickname, product, categories } = broadcast;
  return (
    <Link
      to={`/broadcasts/${id}`}
      onClick={onClick}
      className={`group block rounded-lg ${FOCUS}`}
    >
      <span
        className={`relative isolate block aspect-video overflow-hidden rounded-lg ${tileOf(id)}`}
      >
        {product && (
          <img
            src={product.imageUrl}
            alt=""
            loading="lazy"
            className="size-full object-contain p-2 mix-blend-multiply transition-transform duration-200 motion-safe:group-hover:scale-103"
          />
        )}
        <span className="absolute top-2 left-2">
          <Badges onAir />
        </span>
      </span>
      {/* 제목이 한 줄이어도 옆 카드와 가격의 줄이 맞게 두 줄을 비워 둔다. */}
      <b className="mt-2 line-clamp-2 min-h-[2lh] text-body-14 font-bold break-keep wrap-anywhere">
        {title}
      </b>
      <span className="mt-0.5 block truncate text-caption-13 text-gray-600 dark:text-dark-muted">
        {[hostNickname, ...categories.slice(0, 1)].join(" · ")}
      </span>
      {/* 상품이 없는 방송만 있다가 있는 방송이 켜져도 아래가 밀리지 않게 한 줄을 비워 둔다. */}
      <b className="block min-h-[1lh] text-title-16 font-extrabold tabular-nums">
        {product && won(product.price)}
      </b>
    </Link>
  );
}
