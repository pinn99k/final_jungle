import type { AiEvent, Answer, Question, Story } from "../api/aiBroadcasts";
import { won } from "../ui/format.ts";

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

/**
 * 대본을 상품마다 묶는다. AI가 정한 순서대로이고, 인사처럼 상품이 없는 이야기는 그 뒤, 일이 생겼을 때 하는 말은 맨 뒤에
 * 둔다.
 */
export const groupStories = <T extends Pick<Story, "productId" | "event">>(
  stories: T[],
  order: number[],
) => {
  const told = stories.filter(({ event }) => !event);
  return [
    ...[...order, null].map((productId) => ({
      productId,
      forEvents: false,
      stories: told.filter((story) => story.productId === productId),
    })),
    {
      productId: null,
      forEvents: true,
      stories: stories.filter(({ event }) => event),
    },
  ].filter((group) => group.stories.length > 0);
};

/** 일마다 쓸 수 있는 빈칸. 방송할 때 AI가 채운다. 서버(AiEvent.java)가 이것 말고는 받지 않는다. */
export const BLANKS: Record<AiEvent, string> = {
  SOLD_OUT: "{상품}",
  LOW_STOCK: "{상품}, {남은 수량}",
  ORDER_RUSH: "{상품}, {주문 수}(1분 사이 들어온 주문)",
  VIEWERS_UP: "{시청자 수}(30초 사이 들어온 사람)",
};

/** 고치는 칸에는 한 줄에 예시 하나씩 보인다. 빈 줄은 버린다. */
export const linesOf = (text: string) =>
  text
    .split("\n")
    .map((line) => line.trim())
    .filter(Boolean);

/** 이 화면에서 적은 글. 손대지 않은 것은 없고, 지우기로 한 답은 null이다. */
export type Written = Record<string, string | null | undefined>;

/** 적은 글을 답으로. 손대지 않은 것은 전에 적은 답 그대로이고, 비웠거나 빈칸만 적은 것은 null이다. */
export const answersOf = (
  questions: Pick<Question, "id" | "answer">[],
  written: Written,
): Answer[] =>
  questions.map(({ id, answer }) => {
    const text = written[id];
    return { id, answer: (text === undefined ? answer : text)?.trim() || null };
  });

/** 예시 말의 {가격}을 지금 가격으로 바꿔 보여 준다. */
export const withPrice = (example: string, price?: number) =>
  price === undefined ? example : example.replaceAll("{가격}", won(price));
