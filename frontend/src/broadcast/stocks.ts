import type { OptionOnSale } from "../api/products";

export type StockUpdate = { stock: number; at: number };

/** 재연결 뒤 다시 물은 값은 이전 소식보다 새롭다. 소식은 남은 수량 자체이므로 두 번 와도 한 번만 반영된다. */
export function latestStock(
  option: OptionOnSale,
  update: StockUpdate | undefined,
  askedAt: number,
) {
  return update && update.at >= askedAt
    ? { ...option, stock: update.stock }
    : option;
}
