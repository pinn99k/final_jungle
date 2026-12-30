import type { MyProductDetail, ProductChange } from "../api/products";
import { optionName } from "./optionChoice.ts";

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
