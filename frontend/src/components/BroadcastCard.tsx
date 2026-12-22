import { Link } from "react-router";
import type { Broadcast } from "../api/broadcasts";
import { LiveBadge } from "./LiveBadge";

export function BroadcastCard({ broadcast }: { broadcast: Broadcast }) {
  return (
    <Link to={`/live/${broadcast.id}`} className="flex flex-col gap-2">
      <div className="aspect-[9/16] bg-gray-100 p-2">
        <LiveBadge />
      </div>
      <p className="font-bold">{broadcast.title}</p>
      <p className="text-[13px] text-gray-500">{broadcast.host}</p>
    </Link>
  );
}
