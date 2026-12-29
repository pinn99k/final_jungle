import { won } from "../ui/format.ts";

/** AI가 상품 정보에서 못 찾아 기업에게 묻는 것. productId가 null이면 방송의 모든 상품에 대한 것이다. */
export type Question = {
  id: string;
  productId: number | null;
  question: string;
};

/** 비워 둔 답은 null이다. AI는 그것을 말하지 않는다. */
export type Answer = { id: string; answer: string | null };

/**
 * 대본의 이야기 하나. 할 말을 다 적지 않고, 언제 무엇을 말해도 되는지와 말투를 적는다.
 * 문장은 방송 중에 AI가 앞에서 한 말과 그때 상황을 보고 만든다.
 */
export type Story = {
  id: string;
  /** 보여 줄 상품. 인사처럼 상품이 없으면 null. */
  productId: number | null;
  /** 훑어볼 때 보는 짧은 이름. */
  topic: string;
  /** 이 이야기가 맡은 꼭 할 말. 하나라도 있으면 뺄 수 없다. */
  must: string[];
  /** 말의 근거. 'p1001.무게'는 1001번 상품의 '무게' 칸, 'q1'은 기업의 답이다. */
  facts: string[];
  /** 이 이야기를 꺼내는 때. */
  when: string[];
  /** 말투 예시. 가격은 바뀔 수 있어 숫자 대신 {가격}이라고 적는다. AI가 멈추면 이대로 말한다. */
  examples: string[];
  /** 기업이 고쳤다. */
  edited: boolean;
  /** 기업이 뺐다. 되돌릴 수 있게 지우지 않는다. */
  removed: boolean;
};

const FIELD_NAMES: Record<string, string> = {
  name: "이름",
  price: "가격",
  description: "설명 글",
};

/** 어디를 보고 한 말인지. 상품에 대한 말이 아니면 빈 글자. */
export function sourceOf({ facts, edited }: Pick<Story, "facts" | "edited">) {
  if (edited) return "사장님이 고친 말";
  const fields = facts.flatMap((fact) => {
    const field = /^p\d+\.(.+)$/s.exec(fact)?.[1];
    return field ? [FIELD_NAMES[field] ?? field] : [];
  });
  return [
    fields.length > 0 && `상품 정보의 ${[...new Set(fields)].join(", ")}`,
    fields.length < facts.length && "사장님이 채운 답",
  ]
    .filter(Boolean)
    .join(", ");
}

/** 고치는 칸에는 한 줄에 한 문장씩 보인다. 빈 줄은 말이 아니다. */
export const linesOf = (text: string) =>
  text
    .split("\n")
    .map((line) => line.trim())
    .filter(Boolean);

/** 적은 글을 답으로. 비웠거나 빈칸만 적은 것은 null이다. */
export const answersOf = (
  questions: Question[],
  written: Record<string, string>,
): Answer[] =>
  questions.map(({ id }) => ({ id, answer: written[id]?.trim() || null }));

/** 예시 말의 {가격}을 지금 가격으로 바꿔 보여 준다. */
export const withPrice = (example: string, price?: number) =>
  price === undefined ? example : example.replaceAll("{가격}", won(price));
