import type { BroadcastStatus } from "./broadcasts";
import { get, post, remove } from "./client";

/**
 * 맡긴 뒤 켜지기 전까지의 단계. AI가 상품을 읽고(READING), 기업에게 묻고(ASKING), 대본을 쓰면(WRITING), 기업이
 * 확인하고(REVIEWING), 승인하면 정한 시각을 기다린다(APPROVED).
 */
export type AiStep =
  "READING" | "ASKING" | "WRITING" | "REVIEWING" | "APPROVED";

/** AI가 상품 정보에서 못 찾아 기업에게 묻는 것. productId가 null이면 그 기업의 모든 상품에 대한 것이다. */
export type Question = {
  id: string;
  productId: number | null;
  question: string;
  answer: string | null;
  /** 전에 적은 답을 가져왔으면 그 답을 적은 때. 이번에 새로 물었으면 null. */
  savedAt: string | null;
};

/** 비워 둔 답은 null이다. AI는 그것을 말하지 않고, 전에 적은 답이면 지운다. */
export type Answer = { id: string; answer: string | null };

/** 방송 중에 생기면 알리는 일. */
export type AiEvent = "SOLD_OUT" | "LOW_STOCK" | "ORDER_RUSH" | "VIEWERS_UP";

/**
 * 대본의 이야기 하나. 할 말을 다 적지 않고, 언제 무엇을 말해도 되는지와 말투를 적는다. 문장은 방송 중에 AI가 앞에서
 * 한 말과 그때 상황을 보고 만든다.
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
  /** 말투 예시. 가격은 바뀔 수 있어 숫자 대신 {가격}이라고 적는다. */
  examples: string[];
  /** 기업이 고쳤다. */
  edited: boolean;
  /** 기업이 뺐다. 되돌릴 수 있게 지우지 않는다. */
  removed: boolean;
  /** 이 일이 생겼을 때 하는 말. 보통 이야기는 null. */
  event: AiEvent | null;
};

export type Analysis = {
  /** 요즘 트렌드와 출처. 우리 서비스의 기록처럼 열어 볼 곳이 없으면 url이 null이다. */
  now: { say: string; source: string; url: string | null }[];
  /** 왜 이렇게 방송하는지. */
  plan: string;
  /** 소개할 순서대로 적은 상품 번호. 방송의 모든 상품이 한 번씩 있다. */
  order: number[];
  /** 손님이 사기 전에 망설일 것. */
  worries: string[];
};

export type AiBroadcast = {
  id: number;
  title: string;
  status: BroadcastStatus;
  step: AiStep;
  startsAt: string;
  /** 고를 수 있는 가장 이른 시작 시각. 지났으면 지금부터 고른다. */
  startsFrom: string;
  /** AI가 답하지 않아 다시 시키고 있다. */
  late: boolean;
  /** AI가 아직 상품을 읽는 중이면 null. */
  questions: Question[] | null;
  /** AI가 아직 쓰는 중이면 null. basic은 AI가 답하지 않아 상품 정보로만 채운 기본 대본이다. */
  script: { analysis: Analysis; stories: Story[]; basic: boolean } | null;
  products: { id: number; name: string; imageUrl: string; price: number }[];
};

export type NewAiBroadcast = {
  title: string;
  productIds: number[];
  startsAt: string;
};

/** 같은 requestId로 다시 보내면 새로 맡기지 않고 처음의 답이 온다. */
export const entrustToAi = (requestId: string, written: NewAiBroadcast) =>
  post<AiBroadcast>("/ai-broadcasts", written, {
    "Idempotency-Key": requestId,
  });

/**
 * 지금 이 서버에서 AI에게 맡길 수 있는지. 승인해도 저절로 켜지 않는 서버면 닫혀 있다. leadMinutes는 맡긴
 * 때부터 시작까지 두어야 하는 분이다. testing이면 맡긴 기업의 방송 화면에 시험 칸을 보이고, trial이면 시험 시나리오 화면을 쓸 수 있는 기업이다.
 */
export const fetchAiAvailability = () =>
  get<{
    open: boolean;
    leadMinutes: number;
    testing: boolean;
    trial: boolean;
  }>("/ai-broadcasts/availability");

export type TestKind =
  | "ORDER"
  | "ORDER_RUSH"
  | "JOIN_RUSH"
  | "CHAT_RUSH"
  | "DISCOUNT"
  | "DISCOUNT_END";

export type SentEvent = {
  questions: { nickname: string; text: string }[];
  price: number | null;
  restSeconds: number;
};

/** 방송 중에 일을 일으켜 본다. 주문, 채팅, 가격은 그대로이고 진행자만 듣는다. */
export const sendTestEvent = (id: number, kind: TestKind, productId?: number) =>
  post<SentEvent>(`/ai-broadcasts/${id}/test-events`, { kind, productId });

export const fetchAiBroadcast = (id: number) =>
  get<AiBroadcast>(`/ai-broadcasts/${id}`);

export const answerAi = (id: number, answers: Answer[]) =>
  post<AiBroadcast>(`/ai-broadcasts/${id}/answers`, { answers });

export const changeStory = (
  id: number,
  storyId: string,
  change: Partial<Pick<Story, "examples" | "removed">>,
) => post<AiBroadcast>(`/ai-broadcasts/${id}/stories/${storyId}`, change);

/** 기본 대본을 버리고 AI에게 다시 쓰게 한다. */
export const retryScript = (id: number) =>
  post<AiBroadcast>(`/ai-broadcasts/${id}/retry`);

/** 켜지기 전까지 취소한다. 대본까지 지워서 되돌릴 수 없다. */
export const cancelAiBroadcast = (id: number) =>
  remove<null>(`/ai-broadcasts/${id}`);

export const approveScript = (id: number, startsAt: string) =>
  post<AiBroadcast>(`/ai-broadcasts/${id}/approval`, { startsAt });
