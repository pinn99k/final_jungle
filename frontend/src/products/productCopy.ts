import type { BroadcastProduct } from "../api/broadcasts";
import type { Fact, ProductDetail } from "../api/products";

export type BasicFacts = Pick<
  BroadcastProduct,
  "material" | "care" | "sizeGuide"
>;

export function basicFacts(product: BasicFacts, seller?: string) {
  const rows: [string, string | null | undefined][] = [
    ["파는 곳", seller],
    ["소재", product.material],
    ["관리 방법", product.care],
    ["사이즈표", product.sizeGuide],
  ];
  return rows.filter((row): row is [string, string] => Boolean(row[1]));
}

/** 판매 크기와 사이즈표처럼 값만 우연히 같은 항목은 각각 남긴다. */
export function additionalFeatures(
  product: BasicFacts,
  features: Fact[],
  origin: ProductDetail["origin"],
) {
  const shown = basicFacts(product);
  if (origin?.value) shown.push([origin.label, origin.value]);
  return features.filter(
    ({ label, value }) =>
      !shown.some(([name, text]) => name === label && text === value),
  );
}

/** 판매자 이름을 따로 보여 주는 자리에서 한 번만 읽히게 한다. */
export function productName(name: string, seller?: string | null) {
  return seller && name.startsWith(seller + " ")
    ? name.slice(seller.length).trim() || name
    : name;
}

/** 판매자가 빈 줄로 나눈 첫 문단만 이름 곁에 둔다. 표나 긴 글은 통째로 아래에 남긴다. */
export function descriptionParts(description: string | null) {
  const text = description?.trim() ?? "";
  const [first, ...rest] = text.split(/\r?\n\s*\r?\n/);
  if (
    !first ||
    first.length > 150 ||
    /^(■|- )/.test(first) ||
    first.includes("\n")
  )
    return { intro: "", body: text };
  return { intro: first, body: rest.join("\n\n") };
}
