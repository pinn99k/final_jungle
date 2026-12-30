import { ApiError } from "../api/client";
import type { Order } from "../api/orders";
import { abandonPayment, confirmPayment } from "../api/payments";
import { dropOpened, isLeftOpen, keepOpened, openedPayment } from "./opened";
import { leavesForToss } from "./payGuide";

/** 결제하지 않은 것을 아는 답. 이 주문은 끝났으니 다시 사려면 새 번호로 주문한다. */
export const UNPAID = ["PAYMENT_CANCELED", "PAYMENT_FAILED"];

/** 토스 창이 닫힌 까닭 가운데 손님이 스스로 그만둔 것. 앞은 창, 뒤는 돌아온 주소에 온다. */
const CANCELED = ["USER_CANCEL", "PAY_PROCESS_CANCELED"];

/** 결제됐는지 몇 번, 얼마마다 다시 묻나. 토스는 보통 1초 안에 답한다. 서버가 토스에 다시 묻는 간격(10초)이 두 번 들어간다. */
const ASKS = 12;
const ASK_EVERY_MS = 2_000;

const wait = () => new Promise((done) => setTimeout(done, ASK_EVERY_MS));

type Paying = {
  buyerId: number;
  requestId: string;
  /** 주문을 보낸다. 같은 번호로 다시 보내면 앞의 주문을 이어서 결제한다. */
  place: () => Promise<Order>;
  /** 토스 창이 뜨면 언제까지 결제해야 하는지, 닫히면 null을 준다. 열린 dialog는 토스 창을 가리므로 그동안 치운다. */
  onWindow: (payUntil: string | null) => void;
};

/** 주문하고, 토스 창에서 확인받고, 승인까지 마친다. 결제가 끝난 주문을 준다. */
export async function orderAndPay({
  buyerId,
  requestId,
  place,
  onWindow,
}: Paying): Promise<Order> {
  if (isLeftOpen(requestId)) await giveUp(buyerId);
  const order = await place();
  if (!order.payment) return order;

  const { id, payUntil } = order.payment;
  keepOpened({ id, requestId, from: location.pathname + location.search });
  // 토스 화면으로 넘어가는 휴대폰에는 창이 없다.
  if (!leavesForToss()) onWindow(payUntil);
  let approved;
  try {
    // 결제하지 않는 사람은 토스의 코드를 받지 않는다.
    const { openToss } = await import("./toss");
    approved = await openToss(order.payment, order.totalAmount);
  } catch (error) {
    // 풀지 못했어도 손님에게는 결제하지 않은 것이 먼저다.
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
    const known = ["INVALID_STATE", "PAYMENT_CONFIRMING"];
    if (error instanceof ApiError && known.includes(error.code)) return;
    throw error;
  }
  throw new ApiError("PAYMENT_CANCELED", "결제를 그만뒀어요.");
}

/** 잡아 둔 재고를 푼다. 풀지 못했으면 거짓이고, 그래도 10분 뒤에는 서버가 푼다. */
export async function release(buyerId: number, id: string) {
  try {
    await abandonPayment(buyerId, id);
    return true;
  } catch (failure) {
    console.warn("잡아 둔 재고를 바로 풀지 못했어요.", failure);
    return false;
  }
}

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
  for (let asked = 1; ; asked++) {
    try {
      return await confirmPayment(buyerId, id, approved);
    } catch (error) {
      const unknown = ["PAYMENT_CONFIRMING", "NETWORK", "BAD_RESPONSE"];
      const code = error instanceof ApiError ? error.code : "";
      // 보낸 값이 잘못돼 토스에 부탁하지 않은 것이다. 재고를 풀어야 이 주문이 끝난다.
      if (code === "VALIDATION_ERROR" && (await release(buyerId, id))) {
        throw new ApiError("PAYMENT_FAILED", (error as ApiError).message);
      }
      if (!unknown.includes(code) || asked === ASKS) throw error;
    }
    await wait();
  }
}
