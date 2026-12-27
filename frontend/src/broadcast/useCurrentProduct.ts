import { useState } from "react";
import type { Broadcast, CurrentProduct } from "../api/broadcasts";
import { type Live, useNews } from "../live/useLive";

/**
 * 마지막으로 소개한 상품과, 한 번이라도 소개한 상품들. 읽은 것과 소식 가운데 나중에 바꾼 상품을 고른다. 소식이 거꾸로
 * 오거나 소식보다 늦게 읽어도 옛 상품으로 돌아가지 않는다.
 */
export function useCurrentProduct(loaded: Broadcast | undefined, live: Live) {
  const [news, setNews] = useState<CurrentProduct[]>([]);
  useNews<CurrentProduct>(live, "PRODUCT_CHANGED", (arrived) =>
    setNews((before) => {
      const previous = before.find(
        ({ productId }) => productId === arrived.productId,
      );
      if (previous && previous.eventId >= arrived.eventId) return before;
      return [
        ...before.filter(({ productId }) => productId !== arrived.productId),
        arrived,
      ];
    }),
  );
  const current = news.reduce(later, loaded?.current ?? null);
  const introduced = new Set([
    ...news.map(({ productId }) => productId),
    ...(loaded?.products ?? [])
      .filter((product) => product.introduced)
      .map(({ id }) => id),
  ]);
  return { current, introduced };
}

function later(a: CurrentProduct | null, b: CurrentProduct) {
  return !a || b.eventId > a.eventId ? b : a;
}
