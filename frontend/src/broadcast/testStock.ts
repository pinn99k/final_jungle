import type { ProductChange } from "../api/products";

type Option = { id: number; size: string | null; stock: number };

/** 시험으로 줄인 만큼. 옵션 번호로 찾는다. 그사이 팔린 것까지 되돌리지 않게, 처음 수가 아니라 줄인 수를 적는다. */
export type Taken = Record<string, number>;

/** 진행자가 "거의 다 나갔어요"라고 하는 수. 엔진의 기준(처음 수량의 10%, 10개부터는 적어도 2개)보다 많지 않게 한다. */
export const almostGone = (stock: number) =>
  stock >= 10 ? Math.max(2, Math.floor(stock / 10)) : 1;

const step = (options: Option[], left: (option: Option) => number) =>
  options.flatMap((option) => {
    const to = left(option);
    return to === option.stock
      ? []
      : [{ optionId: option.id, from: option.stock, to }];
  });

/** 가장 많이 남은 사이즈 하나를 거의 다 나간 것으로 만든다. 진행자는 색을 나누지 않고 사이즈로 센다. */
export function thin(options: Option[]): ProductChange["stocks"] {
  const sizes = new Map<string | null, Option[]>();
  for (const option of options)
    sizes.set(option.size, [...(sizes.get(option.size) ?? []), option]);
  const count = (group: Option[]) =>
    group.reduce((sum, { stock }) => sum + stock, 0);
  const most = [...sizes.values()].sort((a, b) => count(b) - count(a))[0] ?? [];
  let left = almostGone(count(most));
  if (left >= count(most)) return [];
  return step(most, ({ stock }) => {
    const kept = Math.min(stock, left);
    left -= kept;
    return kept;
  });
}

export const empty = (options: Option[]) => step(options, () => 0);

export const putBack = (options: Option[], taken: Taken) =>
  step(options, ({ id, stock }) => stock + (taken[id] ?? 0));

/** 줄인 것을 더 적는다. */
export function take(taken: Taken, stocks: ProductChange["stocks"]): Taken {
  const next = { ...taken };
  for (const { optionId, from, to } of stocks)
    next[optionId] = (next[optionId] ?? 0) + from - to;
  return next;
}
