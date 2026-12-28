import { useState } from "react";
import type { Broadcast } from "../api/broadcasts";
import { type Live, useNews } from "../live/useLive";

type StockNews = { stocks: { optionId: number; stock: number }[] };

/**
 * 방송의 상품에 지금 남은 수량을 넣는다. 누가 사거나 취소하면 1초쯤 뒤에 소식이 온다(R-806). 끊겼다 이어지면 방송을 다시 읽으므로,
 * 물어본 뒤에 온 소식만 읽은 값 위에 덮는다.
 */
export function useStocks(
  loaded: (Broadcast & { askedAt: number }) | undefined,
  live: Live,
): Broadcast | undefined {
  const [news, setNews] = useState(
    new Map<number, { stock: number; at: number }>(),
  );
  useNews<StockNews>(live, "STOCK_CHANGED", ({ stocks }) => {
    const at = performance.now();
    setNews((before) => {
      const next = new Map(before);
      for (const { optionId, stock } of stocks)
        next.set(optionId, { stock, at });
      return next;
    });
  });

  if (!loaded || news.size === 0) return loaded;
  const products = loaded.products.map((product) => ({
    ...product,
    options: product.options.map((option) => {
      const arrived = news.get(option.id);
      return arrived && arrived.at >= loaded.askedAt
        ? { ...option, stock: arrived.stock }
        : option;
    }),
  }));
  return { ...loaded, products };
}
