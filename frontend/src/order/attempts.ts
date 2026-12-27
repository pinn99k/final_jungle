/** 사려던 것 하나. */
export type Attempt = {
  /** 다시 보낼 때도 바꾸지 않는다. 그래야 두 번 주문되지 않는다. */
  requestId: string;
  broadcastId: number;
  productId: number;
  optionId: number;
  /** 사기로 한 가격. */
  price: number;
  /** 보냈는데 주문됐는지 답을 듣지 못했으면 보낸 사람. 아직 보내지 않았거나 안 된 것을 알면 null. */
  buyerId: number | null;
};

const KEY = "orderAttempts";

/**
 * 탭의 저장소에 둔다. 로그인하느라 화면을 새로 열거나, 답을 못 받고 새로고침해도 같은 번호로 이어서 산다. 탭을 닫으면
 * 사라진다.
 */
function read(): Attempt[] {
  return JSON.parse(sessionStorage.getItem(KEY) ?? "[]") as Attempt[];
}

/** 이것과, 같은 상품을 고르다 만 것을 뺀다. 답을 못 들은 다른 주문은 같은 상품이어도 남긴다. */
function without({ requestId, broadcastId, optionId }: Attempt) {
  return read().filter(
    (kept) =>
      kept.requestId !== requestId &&
      (kept.buyerId !== null ||
        kept.broadcastId !== broadcastId ||
        kept.optionId !== optionId),
  );
}

export function keepAttempt(attempt: Attempt) {
  sessionStorage.setItem(KEY, JSON.stringify([...without(attempt), attempt]));
}

export function dropAttempt(attempt: Attempt) {
  sessionStorage.setItem(KEY, JSON.stringify(without(attempt)));
}

/** 이 방송에서 사려던 것. 마지막에 남긴 것이 뒤에 온다. 다른 사람이 보낸 것은 뺀다. */
export function keptAttempts(broadcastId: number, memberId: number | null) {
  return read().filter(
    ({ buyerId, ...kept }) =>
      kept.broadcastId === broadcastId &&
      // 로그인이 풀린 사람은 누구인지 몰라 남겨 둔다. 여기서 버리면 다시 로그인했을 때 새 번호로 또 산다.
      (buyerId === null || memberId === null || buyerId === memberId),
  );
}
