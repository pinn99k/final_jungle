import type {
  Fact,
  NewProduct,
  ProductForm,
  ProductQuestion,
} from "../api/products";

/** 질문 하나에 적은 것. 단위는 바꿨을 때만 있다. */
export type Answer = { text: string; unit?: string };

/** 적을 것이 없다고 고르면 이 말로 보낸다. 서버의 ProductQuestion과 같다. */
export const NOTHING = "해당 없음";

/**
 * 답을 담아 두는 이름. 종류를 바꿔도 똑같이 묻는 것(제조자, 제조국)의 답은 남고, 같은 key라도 다르게 묻는 것(세탁
 * 방법과 보관 방법, g과 kg)에는 전에 적은 답이 따라가지 않는다.
 */
export const slotOf = ({ key, label, none, units, options }: ProductQuestion) =>
  [key, label, none ?? "", ...units, ...options].join("|");

/** 지금 묻는 것의 답만 서버가 받는 모양으로 바꾼다. */
export function toDetails(
  { features, notices }: ProductForm,
  answers: Record<string, Answer>,
) {
  const details: NewProduct["details"] = {};
  for (const question of [...features, ...notices]) {
    const { text, unit = question.units[0] } = answers[slotOf(question)] ?? {
      text: "",
    };
    if (!text.trim()) continue;
    details[question.key] =
      question.type === "NUMBER" ? { value: Number(text), unit } : text;
  }
  return details;
}

/** 올리기 전에 확인할 수 있게, 보낼 답을 물은 순서대로 이름과 값으로 적는다. */
export const factsOf = (
  { notices, features }: ProductForm,
  details: NewProduct["details"],
): Fact[] =>
  [...notices, ...features].flatMap(({ key, label, none }) => {
    const answer = details[key];
    if (answer === undefined) return [];
    if (typeof answer === "object") {
      return { label, value: `${answer.value}${answer.unit}` };
    }
    return { label, value: answer === NOTHING ? (none ?? NOTHING) : answer };
  });
