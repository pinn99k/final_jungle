import type { LiveBroadcast } from "../api/broadcasts";
import { won } from "../ui/format";

/** 좁은 목록에서도 가격은 끝까지 보이고, 긴 이름부터 줄인다. */
export function HostAndPrice({
  broadcast: { hostNickname, product },
  selected,
}: {
  broadcast: LiveBroadcast;
  selected?: boolean;
}) {
  return (
    <span
      className={`flex min-w-0 items-center gap-1 text-caption-13 lg:max-xl:text-caption-12 ${selected ? "font-semibold text-brand-600" : "text-gray-500"}`}
    >
      <span className="truncate">{hostNickname}</span>
      {product && (
        <span className="shrink-0 tabular-nums">· {won(product.price)}</span>
      )}
    </span>
  );
}
