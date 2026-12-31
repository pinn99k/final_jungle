import { ApiError } from "../api/client";
import type { Order, ToPay } from "../api/orders";
import { abandonPayment, confirmPayment } from "../api/payments";
import { dropOpened, isLeftOpen, keepOpened, openedPayment } from "./opened";
import { leavesForToss } from "./payGuide";

/** 결제하지 않은 것을 아는 답. 이 주문은 끝났으니 다시 사려면 새 번호로 주문한다. */
export const UNPAID = ["PAYMENT_CANCELED", "PAYMENT_FAILED"];

/** 주문을 보낸 뒤에 들어도, 산 것이 없는 줄 확실히 아는 답. 뒤의 둘은 토스의 키가 없어 승인을 부탁하지 않은 것과, 결제한 뒤에 취소한 것이다. */
const KNOWN = [...UNPAID, "PAYMENT_UNAVAILABLE", "ORDER_CANCELED"];

/** 토스 창이 닫힌 까닭 가운데 손님이 스스로 그만둔 것. 앞은 창, 뒤는 돌아온 주소에 온다. */
const CANCELED = ["USER_CANCEL", "PAY_PROCESS_CANCELED"];

/** 결제됐는지 몇 번, 얼마마다 다시 묻나. 토스는 보통 1초 안에 답한다. 서버가 토스에 다시 묻는 간격(10초)이 두 번 들어간다. */
const ASKS = 12;
const ASK_EVERY_MS = 2_000;

const wait = () => new Promise((done) => setTimeout(done, ASK_EVERY_MS));

/** 그만둘 수 없다는 답. 같은 주문을 다른 창에서 앞은 이미 결제했고, 뒤는 승인의 답을 기다린다. */
const GOING_ON = ["INVALID_STATE", "PAYMENT_CONFIRMING"];

type Paying = {
  buyerId: number;
  requestId: string;
  /** 주문을 보낸다. 같은 번호로 다시 보내면 앞의 주문을 이어서 결제한다. */
  place: () => Promise<Order>;
  /** 토스 창이 뜨면 언제까지 결제해야 하는지, 닫히면 null을 준다. 열린 dialog는 토스 창을 가리므로 그동안 치운다. */
  onWindow: (payUntil: string | null) => void;
};

/** 주문하고, 토스 창에서 확인받고, 승인까지 마친다. 결제가 끝난 주문을 준다. */
export async function orderAndPay(paying: Paying): Promise<Order> {
  const { buyerId, requestId, place } = paying;
  if (isLeftOpen(requestId)) await giveUp(buyerId);
  const order = await place();
  if (!order.payment) return order;
  try {
    return await pay(order.payment, order.totalAmount, paying).catch(
      (error) => {
        // 같은 주문을 다른 창에서 이미 결제했다. 같은 번호로 물으면 그 주문이 온다.
        if (codeOf(error) === "INVALID_STATE") return place();
        throw error;
      },
    );
  } catch (error) {
    if (KNOWN.includes(codeOf(error))) throw error;
    // 주문은 이미 보냈다. 로그인이 풀렸다는 답이라도 보내지 않은 것이 아니라, 결제됐는지 모르는 것이다.
    console.warn("결제됐는지 확인하지 못했어요.", error);
    throw new ApiError("PAYMENT_CONFIRMING", "결제됐는지 확인하지 못했어요.");
  }
}

async function pay(
  payment: ToPay,
  amount: number,
  { buyerId, requestId, onWindow }: Paying,
) {
  const { id, payUntil } = payment;
  keepOpened({ id, requestId, from: location.pathname + location.search });
  // 토스 화면으로 넘어가는 휴대폰에는 창이 없다.
  if (!leavesForToss()) onWindow(payUntil);
  let approved;
  try {
    // 결제하지 않는 사람은 토스의 코드를 받지 않는다.
    const { openToss } = await import("./toss");
    approved = await openToss(payment, amount);
  } catch (error) {
    // 창은 이미 닫혔다. 그만둔 답을 기다리는 동안 구매 창을 다시 보인다.
    onWindow(null);
    await release(buyerId, id);
    throw whyClosed(error);
  } finally {
    dropOpened();
    onWindow(null);
  }
  return confirmUntilKnown(buyerId, id, approved);
}

/** 결제하러 갔다가 결제하지 않고 뒤로 왔다. 창을 닫은 것과 같다. 그사이 결제했으면 앞의 주문을 이어서 묻는다. */
async function giveUp(buyerId: number) {
  const { id } = openedPayment()!;
  dropOpened();
  try {
    await abandonPayment(buyerId, id);
  } catch (error) {
    if (GOING_ON.includes(codeOf(error))) return;
    throw error;
  }
  throw new ApiError("PAYMENT_CANCELED", "결제를 그만뒀어요.");
}

/**
 * 결제를 그만두고 잡아 둔 재고를 푼다. 그만둔 것이 확인돼야 끝나고, 그때만 결제하지 않았다고 말할 수 있다. 이미 결제했으면
 * INVALID_STATE를, 끝내 답을 못 들었으면 마지막 까닭을 던진다. 답을 못 들었어도 10분 뒤에는 서버가 재고를 푼다.
 */
export const release = (buyerId: number, id: string) =>
  untilKnown(() => abandonPayment(buyerId, id));

/** 결제하지 않고 창이 닫힌 까닭. */
export function whyClosed(error: unknown) {
  const code = codeOf(error);
  if (CANCELED.includes(code)) {
    return new ApiError("PAYMENT_CANCELED", "결제를 그만뒀어요.");
  }
  console.warn("토스 창에서 결제하지 못했어요.", error);
  return new ApiError("PAYMENT_FAILED", reasonOf(code));
}

/** 토스가 던진 것의 코드. */
export const codeOf = (error: unknown) =>
  error && typeof error === "object" && "code" in error
    ? String(error.code)
    : "";

/** 돌아온 주소의 글은 누구나 바꿔 적을 수 있다. 그대로 보이지 않고 코드만 본다. */
function reasonOf(code: string) {
  if (code === "REJECT_CARD_COMPANY") return "카드사에서 결제를 거절했어요.";
  return "결제 창에서 결제를 마치지 못했어요.";
}

/** 승인을 부탁하고 답을 들을 때까지 묻는다. 끝내 못 들으면 마지막 까닭을 던지고, 그때는 결제됐는지 모르는 것이다. */
export async function confirmUntilKnown(
  buyerId: number,
  id: string,
  approved: { paymentKey: string; amount: number },
) {
  try {
    return await untilKnown(() => confirmPayment(buyerId, id, approved));
  } catch (error) {
    // 보낸 값이 잘못돼 토스에 부탁하지 않은 것이다. 재고를 풀어야 이 주문이 끝난다.
    if (codeOf(error) !== "VALIDATION_ERROR") throw error;
    await release(buyerId, id);
    throw new ApiError("PAYMENT_FAILED", (error as ApiError).message);
  }
}

/** 답을 못 들었거나 아직 모른다는 답이면 들을 때까지 다시 묻는다. */
async function untilKnown<T>(ask: () => Promise<T>) {
  const unknown = ["PAYMENT_CONFIRMING", "NETWORK", "BAD_RESPONSE"];
  for (let asked = 1; ; asked++) {
    try {
      return await ask();
    } catch (error) {
      if (!unknown.includes(codeOf(error)) || asked === ASKS) throw error;
    }
    await wait();
  }
}
