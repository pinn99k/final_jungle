import { useState } from "react";
import type { CurrentProduct } from "../api/broadcasts";
import { type Live, useNews } from "../live/useLive";

/** 읽은 것과 소식 가운데 나중에 바꾼 상품. 소식이 거꾸로 오거나 소식보다 늦게 읽어도 옛 상품으로 돌아가지 않는다. */
export function useCurrentProduct(loaded: CurrentProduct | null, live: Live) {
  const [news, setNews] = useState<CurrentProduct | null>(null);
  useNews<CurrentProduct>(live, "PRODUCT_CHANGED", (arrived) =>
    setNews((before) => later(before, arrived)),
  );
  return later(loaded, news);
}

function later(a: CurrentProduct | null, b: CurrentProduct | null) {
  if (!a || !b) return a ?? b;
  return b.eventId > a.eventId ? b : a;
}
