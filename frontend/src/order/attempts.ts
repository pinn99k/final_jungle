import type { Delivery } from "../api/addresses";

/** 사려던 것 하나. */
export type Attempt = {
  /** 다시 보낼 때도 바꾸지 않는다. 그래야 두 번 주문되지 않는다. */
  requestId: string;
  broadcastId: number;
  productId: number;
  /** 색과 크기를 아직 고르지 않았으면 null. */
  optionId: number | null;
  /** 사기로 한 가격. */
  price: number;
  /** 보냈는데 주문됐는지 답을 듣지 못했으면 보낸 사람. 아직 보내지 않았거나 안 된 것을 알면 null. */
  buyerId: number | null;
  /** 보낼 때 본 받는 곳. 다시 물을 때도 이것을 보낸다. */
  delivery?: Delivery;
};

const KEY = "orderAttempts";

/**
 * 탭의 저장소에 둔다. 로그인하느라 화면을 새로 열거나, 답을 못 받고 새로고침해도 같은 번호로 이어서 산다. 탭을 닫으면
 * 사라진다.
 *
 * 저장소가 막혔거나 꽉 찬 브라우저에서도 살 수 있게 여기에도 둔다. 그때는 새로고침하면 사라진다.
 */
let attempts: Attempt[] | undefined;

function read() {
  return (attempts ??= load());
}

function load(): Attempt[] {
  try {
    const saved: unknown = JSON.parse(sessionStorage.getItem(KEY) ?? "[]");
    if (Array.isArray(saved)) return saved;
    console.warn("사던 것을 읽지 못했어요.", saved);
  } catch (error) {
    console.warn("사던 것을 읽지 못했어요.", error);
  }
  return [];
}

function write(next: Attempt[]) {
  attempts = next;
  try {
    sessionStorage.setItem(KEY, JSON.stringify(next));
  } catch (error) {
    console.warn("사던 것을 탭에 남기지 못했어요.", error);
  }
}

/** 이것과, 같은 상품을 고르다 만 것을 뺀다. 답을 못 들은 다른 주문은 같은 상품이어도 남긴다. */
function without({ requestId, broadcastId, productId }: Attempt) {
  return read().filter(
    (kept) =>
      kept.requestId !== requestId &&
      (kept.buyerId !== null ||
        kept.broadcastId !== broadcastId ||
        kept.productId !== productId),
  );
}

export function keepAttempt(attempt: Attempt) {
  write([...without(attempt), attempt]);
}

export function dropAttempt(attempt: Attempt) {
  write(without(attempt));
}

/** 다른 화면에서 결과를 봤다. 돌아와서 다시 묻지 않는다. */
export function forgetAttempt(requestId: string) {
  write(read().filter((kept) => kept.requestId !== requestId));
}

/** 이 방송에서 이 사람이 사려던 것. 마지막에 남긴 것이 뒤에 온다. 다른 사람이 보낸 것은 뺀다. */
export function keptAttempts(broadcastId: number, memberId: number | null) {
  return read().filter(
    (kept) =>
      kept.broadcastId === broadcastId &&
      (kept.buyerId === null || kept.buyerId === memberId),
  );
}
