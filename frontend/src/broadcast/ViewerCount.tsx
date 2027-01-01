import type { Live } from "../live/useLive";
import { comma } from "../ui/format";
import { useViewerCount } from "./useViewerCount";

export function ViewerCount({ live }: { live: Live }) {
  const count = useViewerCount(live);
  return <ViewerCountBadge count={count} />;
}

export function ViewerCountBadge({ count }: { count: number | undefined }) {
  if (count === undefined) return null;
  return (
    <span className="pointer-events-none rounded-md bg-white/95 px-2 text-caption-12 font-bold leading-6 whitespace-nowrap text-gray-900 tabular-nums">
      <span className="sr-only">현재 시청자 </span>
      {comma(count)}명
    </span>
  );
}
