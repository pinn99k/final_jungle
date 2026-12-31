import type { OptionOnSale } from "../api/products";

/** 옵션 하나에 적을 수 있는 재고. 서버의 ProductOption.MAX_STOCK과 같다. */
export const MOST_STOCK = 100_000;

/** 고른 색과 크기. 아직 고르지 않았으면 null이다. */
export type Picked = Pick<OptionOnSale, "color" | "size">;

/** "아이보리 / M". 나누지 않고 파는 상품이면 null이다. 서버의 ProductOption.NAME과 같다. */
export const optionName = ({ color, size }: Picked) =>
  [color, size].filter(Boolean).join(" / ") || null;

/** 고른 것까지 부르는 상품의 이름. 같은 상품을 색만 다르게 담거나 산 것을 가려 부른다. */
export const withOption = (name: string, option: string | null) =>
  option ? `${name}, ${option}` : name;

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

export function availableInstead(options: OptionOnSale[], picked: Picked) {
  if (!picked.color) return [];
  return options
    .filter(
      (o) =>
        o.color === picked.color &&
        o.size &&
        o.stock === 0 &&
        (!picked.size || o.size === picked.size),
    )
    .flatMap((o) => {
      const colors = options
        .filter(
          (other) =>
            other.size === o.size &&
            other.stock > 0 &&
            other.color !== picked.color,
        )
        .map((other) => other.color)
        .filter(Boolean);
      return colors.length ? [{ size: o.size, colors }] : [];
    });
}
