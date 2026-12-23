import { Link } from "react-router";
import { type Broadcast, featuredProduct } from "../api/broadcasts";
import { LiveBadge } from "./LiveBadge";
import { ProductImage } from "./ProductImage";
import { dateTime } from "./dateTime";

export function BroadcastCard({ broadcast }: { broadcast: Broadcast }) {
  return (
    <Link to={`/live/${broadcast.id}`} className="flex flex-col gap-2">
      <div className="relative">
        <ProductImage
          product={featuredProduct(broadcast)}
          className="aspect-[9/16] w-full"
        />
        <div className="absolute top-2 left-2">
          {broadcast.status === "LIVE" ? (
            <LiveBadge />
          ) : (
            <span className="inline-block rounded-[2px] bg-white px-2 py-0.5 text-xs font-bold">
              예정
            </span>
          )}
        </div>
      </div>
      <p className="font-bold">{broadcast.title}</p>
      <p className="text-[13px] text-gray-500">
        {broadcast.host}
        {broadcast.status === "SCHEDULED" &&
          ` · ${dateTime(broadcast.startsAt)}`}
      </p>
    </Link>
  );
}
