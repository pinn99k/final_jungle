import type { ProductForm, ProductOption } from "../api/products";

/** 색과 크기를 고르고 조합마다 적은 재고. */
export type OptionDraft = {
  colors: string[];
  sizes: string[];
  /** 크기를 고를 때 보던 목록. 종류를 바꿔 목록이 달라지면 고른 크기를 쓰지 않는다. 옷의 M이 신발의 크기로 남지 않는다. */
  sizesFrom: string;
  /** 이름은 combosOf가 만든다. 고르기를 뺐다가 다시 골라도 적은 재고가 남는다. */
  stocks: Record<string, string>;
};

export const NO_OPTIONS: OptionDraft = {
  colors: [],
  sizes: [],
  sizesFrom: "",
  stocks: {},
};

/** 서버도 이보다 많으면 받지 않는다. */
const MOST = 100;

/** 나누지 않을 때의 이름. */
const WHOLE = "";

/** 지금 종류에서 고른 크기. */
export const sizesOf = (form: ProductForm | undefined, draft: OptionDraft) =>
  String(form?.sizes) === draft.sizesFrom ? draft.sizes : [];

/** 지금 종류와 고른 것으로 생기는 조합. */
export function combosOf(form: ProductForm | undefined, draft: OptionDraft) {
  const { colors, stocks } = draft;
  const sizes = sizesOf(form, draft);
  const picked: (string | null)[] = form?.color ? colors : [];
  const sized: (string | null)[] = sizes;
  const combos = (picked.length ? picked : [null]).flatMap((color) =>
    (sized.length ? sized : [null]).map((size) => ({ color, size })),
  );
  return combos.map((combo) => {
    const key =
      combo.color === null && combo.size === null
        ? WHOLE
        : JSON.stringify([combo.color, combo.size]);
    return { ...combo, key, stock: stocks[key] ?? "" };
  });
}

/**
 * 색이나 크기를 바꿔 고른다. 앞뒤로 조합이 하나뿐이면 적은 재고를 옮긴다. 재고를 적은 뒤에 색을 골라도 남는다.
 * 새로 고른 색이나 크기에 전에 적은 수가 있으면 그 수를 쓴다. 옮기면 다른 색의 재고가 된다.
 */
export function choose(
  form: ProductForm | undefined,
  draft: OptionDraft,
  changed: Partial<OptionDraft>,
): OptionDraft {
  const next = { ...draft, ...changed };
  const [before, ...others] = combosOf(form, draft);
  const [after, ...more] = combosOf(form, next);
  if (others.length || more.length) return next;
  const added = divisionsOf(after) > divisionsOf(before);
  const stock = (added && after.stock) || before.stock;
  return { ...next, stocks: { ...next.stocks, [after.key]: stock } };
}

const divisionsOf = (combo: { color: string | null; size: string | null }) =>
  [combo.color, combo.size].filter((part) => part !== null).length;

/** 재고를 비운 조합은 팔지 않는 것이라 보내지 않는다. */
export const toOptions = (form: ProductForm, draft: OptionDraft) =>
  combosOf(form, draft)
    .filter(({ stock }) => stock)
    .map(({ color, size, stock }): ProductOption => ({
      color,
      size,
      stock: Number(stock),
    }));

/**
 * 올리기 전에 고칠 것. 없으면 undefined.
 *
 * @param writing 색과 크기 칸에 적었지만 넣기를 누르지 않은 말. 재고를 물어야 해서 태그처럼 저절로 넣지 않는다
 */
export function problemIn(
  form: ProductForm,
  draft: OptionDraft,
  writing: string[],
) {
  const options = toOptions(form, draft);
  const left = writing.find((written) => written.trim());
  if (left) {
    return `아직 넣지 않은 말이 있어요: ${left.trim()}. 넣기를 누르거나 지워 주세요.`;
  }
  if (form.color?.required && !draft.colors.length) {
    return `${form.color.label}을 골라 주세요.`;
  }
  if (options.every(({ stock }) => stock === 0)) {
    return "재고를 1개 이상 적어 주세요.";
  }
  if (options.length > MOST) {
    return `색과 크기의 조합은 ${MOST}개까지 만들 수 있어요.`;
  }
}
