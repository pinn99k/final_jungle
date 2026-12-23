import { Link } from "react-router";
import { type Broadcast, featuredProduct } from "../api/broadcasts";
import { LiveBadge } from "./LiveBadge";
import { ProductImage } from "./ProductImage";

export function BroadcastCard({ broadcast }: { broadcast: Broadcast }) {
  return (
    <Link to={`/live/${broadcast.id}`} className="flex flex-col gap-2">
      <div className="relative">
        <ProductImage
          product={featuredProduct(broadcast)}
          className="aspect-[9/16] w-full"
        />
        <div className="absolute top-2 left-2">
          <LiveBadge />
        </div>
      </div>
      <p className="font-bold">{broadcast.title}</p>
      <p className="text-[13px] text-gray-500">{broadcast.host}</p>
    </Link>
  );
}
