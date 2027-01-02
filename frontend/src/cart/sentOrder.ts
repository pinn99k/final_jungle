import type { Delivery } from "../api/addresses";

/** 장바구니에서 보낸 주문. */
export type SentOrder = {
  /** 다시 보내도 한 번만 주문되게 하는 번호. */
  requestId: string;
  buyerId: number;
  /** 보낼 때 본 받는 곳. 다시 물을 때도 이것을 보낸다. 배포 전에 남긴 것에는 없다. */
  delivery?: Delivery;
  items: {
    optionId: number;
    broadcastId: number | null;
    quantity: number;
    /** 화면에서 본 가격. */
    unitPrice: number;
  }[];
};

/** 그 주문에 온 답. 새로 고쳐 잊었으면 없다. */
export type Answer = {
  status: "idle" | "pending" | "success" | "error";
  code?: string;
  /** 됐는지 몰라서 다시 물은 것인가. */
  again?: boolean;
};

/** 주문되지 않은 것을 아는 답. */
const REFUSED = [
  "OUT_OF_STOCK",
  "PRICE_CHANGED",
  "CART_CHANGED",
  "ADDRESS_CHANGED",
  "INVALID_STATE",
  "ORDER_CANCELED",
  "PAYMENT_CANCELED",
  "PAYMENT_FAILED",
  "PAYMENT_UNAVAILABLE",
  "NOT_FOUND",
  "VALIDATION_ERROR",
] as const;
export type Refused = (typeof REFUSED)[number];

/** 주문을 찾아보기 전에 막힌 답. 앞서 보낸 것이 주문됐는지는 이 답으로 알 수 없다. */
const BLOCKED = ["UNAUTHORIZED", "FORBIDDEN"];

export const isRefused = (code: string): code is Refused =>
  (REFUSED as readonly string[]).includes(code);
export const isBlocked = (code: string) => BLOCKED.includes(code);

/** 보낸 주문이 어떻게 됐는지. unsure이면 주문됐는지 모르니 같은 번호로만 다시 물어야 한다. */
export function stateOf(
  answer: Answer | undefined,
): "sending" | "known" | "unsure" {
  if (answer?.status === "pending") return "sending";
  if (answer?.status === "success") return "known";
  if (answer?.status !== "error") return "unsure";
  const { code = "", again = false } = answer;
  return isRefused(code) || (isBlocked(code) && !again) ? "known" : "unsure";
}

const KEY = "cartOrders";

/**
 * 답을 볼 때까지 탭의 저장소에 둔다. 화면을 떠났다 오거나 새로 고쳐도 같은 번호로 다시 묻는다. 잊으면 새 번호로 보내게
 * 되고, 앞의 주문이 장바구니를 비웠으므로 산 것을 '주문하지 않았다'고 알린다.
 *
 * 저장소가 막힌 브라우저에서도 떠났다 온 것은 알게 여기에도 둔다.
 */
let orders: SentOrder[] | undefined;

function read() {
  return (orders ??= load());
}

function load(): SentOrder[] {
  try {
    const saved: unknown = JSON.parse(sessionStorage.getItem(KEY) ?? "[]");
    if (Array.isArray(saved)) return saved;
    console.warn("보낸 주문을 읽지 못했어요.", saved);
  } catch (error) {
    console.warn("보낸 주문을 읽지 못했어요.", error);
  }
  return [];
}

function write(next: SentOrder[]) {
  orders = next;
  try {
    sessionStorage.setItem(KEY, JSON.stringify(next));
  } catch (error) {
    console.warn("보낸 주문을 탭에 남기지 못했어요.", error);
  }
}

const without = ({ requestId }: Pick<SentOrder, "requestId">) =>
  read().filter((order) => order.requestId !== requestId);

export const keepSent = (order: SentOrder) => write([...without(order), order]);

export const dropSent = (order: Pick<SentOrder, "requestId">) =>
  write(without(order));

/** 이 사람이 보내고 아직 답을 보지 못한 주문. 다른 사람이 보낸 것은 그 사람이 돌아올 때까지 남겨 둔다. */
export const keptSent = (buyerId: number) =>
  read().findLast((order) => order.buyerId === buyerId);
