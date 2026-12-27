import { Link } from "react-router";
import type { LiveBroadcast } from "../api/broadcasts";
import { Badges } from "../ui/Badges";
import { won } from "../ui/format";
import { FOCUS } from "../ui/parts";

/** 여러 방송을 늘어놓을 때의 방송 하나. 상품 카드와 크기가 같다. */
export function LiveCard({ broadcast }: { broadcast: LiveBroadcast }) {
  const { id, title, hostNickname, product } = broadcast;
  return (
    <Link to={`/broadcasts/${id}`} className={`group block ${FOCUS}`}>
      <span className="relative mb-3 block aspect-square overflow-hidden rounded-lg bg-gray-100">
        {product && (
          <img
            src={product.imageUrl}
            alt=""
            loading="lazy"
            className="size-full object-cover transition-transform duration-200 motion-safe:group-hover:scale-103"
          />
        )}
        <span className="absolute top-2 left-2">
          <Badges onAir />
        </span>
      </span>
      <span className="block truncate text-caption-12 font-bold">
        {hostNickname}
      </span>
      <b className="mt-1 line-clamp-2 text-title-16 font-bold break-keep wrap-anywhere">
        {title}
      </b>
      {product && (
        <span className="mt-1 block truncate text-body-14 text-gray-500">
          {product.name} · {won(product.price)}
        </span>
      )}
    </Link>
  );
}
