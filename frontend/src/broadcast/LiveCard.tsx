import { Link } from "react-router";
import type { LiveBroadcast } from "../api/broadcasts";
import { Badges } from "../ui/Badges";
import { PlayIcon } from "../ui/icons";
import { HostAndPrice } from "./HostAndPrice";
import { BroadcastThumbnail } from "./Poster";
import { FOCUS } from "../ui/parts";

/** 여러 방송을 늘어놓을 때의 방송 하나. 정사각인 상품 카드와 구별되게 영상처럼 가로로 길다. */
export function LiveCard({ broadcast }: { broadcast: LiveBroadcast }) {
  const { id, title, product } = broadcast;
  return (
    <Link
      to={`/broadcasts/${id}`}
      className={`group flex h-full flex-col rounded-xl ${FOCUS}`}
    >
      <span className="relative block aspect-video overflow-hidden rounded-xl bg-gray-100">
        <BroadcastThumbnail
          image={product?.imageUrl}
          className="absolute inset-0 size-full motion-safe:transition-transform motion-safe:duration-200 motion-safe:group-hover:scale-105 motion-safe:group-focus-visible:scale-105"
        />
        <span className="absolute top-2 left-2">
          <Badges onAir />
        </span>
        <span className="absolute right-2 bottom-2 grid size-6 place-items-center rounded-full bg-white/95 text-brand-600 group-hover:bg-brand-600 group-hover:text-white motion-safe:transition-colors">
          <PlayIcon className="size-4" />
        </span>
      </span>
      <b
        title={title}
        className="mt-2 mb-1 line-clamp-2 text-body-14 font-bold break-keep wrap-anywhere group-hover:text-brand-600"
      >
        {title}
      </b>
      <span className="mt-auto">
        <HostAndPrice broadcast={broadcast} />
      </span>
    </Link>
  );
}
