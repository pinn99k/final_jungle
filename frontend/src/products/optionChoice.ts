import type { OptionOnSale } from "../api/products";

/** 고른 색과 크기. 아직 고르지 않았으면 null이다. */
export type Picked = Pick<OptionOnSale, "color" | "size">;

/** "아이보리 / M". 나누지 않고 파는 상품이면 null이다. 서버의 ProductOption.NAME과 같다. */
export const optionName = ({ color, size }: Picked) =>
  [color, size].filter(Boolean).join(" / ") || null;

/** "패딩 아이보리 / M". 같은 상품을 색만 달리 담았을 때 어느 것인지 알린다. */
export const fullName = (item: { name: string; optionName: string | null }) =>
  [item.name, item.optionName].filter(Boolean).join(" ");

/** 고를 수 있는 색이나 크기를 기업이 올린 순서대로. 나누지 않으면 비어 있다. */
export const namesOf = (options: OptionOnSale[], part: keyof Picked) => [
  ...new Set(
    options.map((option) => option[part]).filter((name) => name !== null),
  ),
];

/** 하나뿐이라 고를 것이 없는 것은 골라 둔다. */
export function pickedAtFirst(options: OptionOnSale[]): Picked {
  const only = (names: string[]) => (names.length === 1 ? names[0] : null);
  return {
    color: only(namesOf(options, "color")),
    size: only(namesOf(options, "size")),
  };
}

export const findOption = (options: OptionOnSale[], { color, size }: Picked) =>
  options.find((option) => option.color === color && option.size === size);

/** 아직 고르지 않은 것. "색상과 크기를"처럼 뒤에 말을 이어 쓴다. 모두 골랐으면 빈 글자다. */
export function unpicked(options: OptionOnSale[], picked: Picked) {
  const color = !picked.color && namesOf(options, "color").length > 0;
  const size = !picked.size && namesOf(options, "size").length > 0;
  if (size) return color ? "색상과 크기를" : "크기를";
  return color ? "색상을" : "";
}
