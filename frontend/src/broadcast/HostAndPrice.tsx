import type { BroadcastSummary } from "../api/broadcasts";
import { won } from "../ui/format";

/** 좁은 목록에서도 가격은 끝까지 보이고, 긴 이름부터 줄인다. */
export function HostAndPrice({
  broadcast: { hostNickname, product },
  selected,
}: {
  broadcast: BroadcastSummary;
  selected?: boolean;
}) {
  return (
    <span className="flex min-w-0 items-center justify-between gap-1 text-caption-13 lg:max-xl:text-caption-12">
      <span title={hostNickname} className="truncate font-medium text-gray-500">
        {hostNickname}
      </span>
      {product && (
        <b
          className={`shrink-0 font-extrabold tabular-nums ${selected ? "text-brand-600" : "text-gray-900"}`}
        >
          {won(product.price)}
        </b>
      )}
    </span>
  );
}
