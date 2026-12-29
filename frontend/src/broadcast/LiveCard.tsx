import { Link } from "react-router";
import type { LiveBroadcast } from "../api/broadcasts";
import { Badges } from "../ui/Badges";
import { HostAndPrice } from "./HostAndPrice";
import storefront from "./salgu.webp";
import { FOCUS } from "../ui/parts";

/** 여러 방송을 늘어놓을 때의 방송 하나. 정사각인 상품 카드와 구별되게 영상처럼 가로로 길다. */
export function LiveCard({ broadcast }: { broadcast: LiveBroadcast }) {
  const { id, title, product } = broadcast;
  return (
    <Link
      to={`/broadcasts/${id}`}
      className={`group block rounded-lg ${FOCUS}`}
    >
      <span className="relative block aspect-video overflow-hidden rounded-lg bg-gray-100">
        <img
          src={product?.imageUrl ?? storefront}
          alt=""
          loading="lazy"
          className={`size-full motion-safe:transition-transform motion-safe:duration-200 motion-safe:group-hover:scale-103 ${product ? "object-cover" : "bg-brand-50 object-contain"}`}
        />
        <span className="absolute top-1.5 left-1.5">
          <Badges onAir />
        </span>
      </span>
      <b className="mt-2 line-clamp-2 text-body-14 font-bold break-keep wrap-anywhere">
        {title}
      </b>
      <HostAndPrice broadcast={broadcast} />
    </Link>
  );
}
