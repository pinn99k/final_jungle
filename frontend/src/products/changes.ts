import type { MyProductDetail, ProductChange } from "../api/products";
import { MOST_STOCK, optionName } from "./optionChoice.ts";

/** 칸에 적은 그대로. 손대지 않은 칸은 없다. */
export type ChangeDraft = { price?: string; stocks: Record<number, string> };

export const NO_CHANGE: ChangeDraft = { stocks: {} };

/** 적은 것 가운데 화면에 보이던 값과 다른 것만. 바꾼 것이 없으면 undefined. */
export function changeFrom(
  { price, priceLocked, options }: MyProductDetail,
  draft: ChangeDraft,
): ProductChange | undefined {
  const to = Number(draft.price ?? price);
  const stocks = options.flatMap(({ id, stock }) => {
    const to = Number(draft.stocks[id] ?? stock);
    return to === stock ? [] : { optionId: id, from: stock, to };
  });
  // 적는 사이 방송이 시작됐으면 가격은 빼고 재고만 보낸다.
  const changed = !priceLocked && to !== price;
  if (!changed && !stocks.length) return undefined;
  return { ...(changed && { price: { from: price, to } }), stocks };
}

/**
 * 다시 읽은 재고에 맞춘다. 적은 수를 그대로 두면 그사이 팔린 만큼을 더 늘리게 된다. 보이던 값으로 되돌려 적은 것은 바꾸려던 것이
 * 아니라서 뺀다. 품절인 칸에 되돌려 적은 0이 남으면 그사이 들어온 재고를 없앤다.
 */
export const rebase = (
  draft: ChangeDraft,
  seen: MyProductDetail,
  { options }: MyProductDetail,
): ChangeDraft => ({
  price: Number(draft.price) === seen.price ? undefined : draft.price,
  stocks: Object.fromEntries(
    options.flatMap(({ id, stock }) => {
      const typed = draft.stocks[id];
      const before = seen.options.find((option) => option.id === id)?.stock;
      if (!typed || before === undefined) return [];
      const to = Number(typed);
      if (to === before) return [];
      const moved = Math.min(MOST_STOCK, Math.max(0, stock + to - before));
      return [[id, String(to && moved)]];
    }),
  ),
});

/** 저장하는 사이 팔리거나 해서 적은 것과 다르게 저장된 재고. */
export const movedMeanwhile = (
  { stocks }: ProductChange,
  { options }: MyProductDetail,
) =>
  stocks.flatMap(({ optionId, to }) => {
    const option = options.find(({ id }) => id === optionId);
    if (!option || option.stock === to) return [];
    return { name: optionName(option) ?? "재고", typed: to, now: option.stock };
  });
