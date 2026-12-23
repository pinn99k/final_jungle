import { ApiError } from "./client";

// 예시 값을 메모리에서 찾고 바꾼다. 서버를 다 붙이면 이 파일은 지운다.
type Item = { id: number };

// 주소에서 온 번호는 글자라서 글자로 맞춰 비교한다.
const sameId = (id: number | string) => (item: Item) =>
  String(item.id) === String(id);

export function findById<T extends Item>(
  items: T[],
  id: number | string,
  message: string,
) {
  const item = items.find(sameId(id));
  if (!item) throw new ApiError("NOT_FOUND", message);
  return item;
}

export function updateById<T extends Item>(
  items: T[],
  id: number | string,
  change: (item: T) => Partial<NoInfer<T>>,
) {
  const isTarget = sameId(id);
  return items.map((item) =>
    isTarget(item) ? { ...item, ...change(item) } : item,
  );
}

export const nextId = (items: Item[]) =>
  Math.max(0, ...items.map(({ id }) => id)) + 1;
