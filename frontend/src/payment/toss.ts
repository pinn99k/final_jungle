import { ANONYMOUS, loadTossPayments } from "@tosspayments/tosspayments-sdk";
import type { ToPay } from "../api/orders";
import { codeOf } from "./pay";

/**
 * 창을 띄울 수 없는 곳이라는 답. 문서에는 앞의 것이 온다고 적혀 있지만 휴대폰에서 실제로 오는 것은 뒤의 것이다. 뒤의 것은 보낸
 * 값이 잘못됐을 때도 오는데, 그때는 넘어가는 방식도 같은 답으로 끝난다.
 */
const NO_WINDOW = ["NOT_SUPPORTED_PROMISE", "INVALID_PARAMETERS"];

/** 토스 화면으로 넘어가기를 이만큼 기다린다. */
const LEAVE_MS = 15_000;

/**
 * 토스의 결제창(구버전)을 연다. 손님이 카드를 확인하면 결제 번호를 준다. 아직 결제된 것은 아니다.
 *
 * 컴퓨터에서는 보던 화면 위에 창이 떠서 방송이 이어진다. 토스는 휴대폰에서 이 방식을 받지 않아, 그때는 토스 화면으로
 * 넘어갔다가 `/payment`로 돌아온다. 넘어가면 이 함수는 끝나지 않는다.
 */
export async function openToss(payment: ToPay, amount: number) {
  const toss = await loadTossPayments(payment.clientKey);
  // 누구인지 토스에 알리지 않는다.
  const checkout = toss.payment({ customerKey: ANONYMOUS });
  const request = {
    method: "CARD" as const,
    amount: { currency: "KRW" as const, value: amount },
    orderId: payment.id,
    orderName: payment.orderName,
  };
  try {
    // 돌아올 주소를 주지 않으면 결과를 바로 준다. SDK의 타입은 두 방식을 가려 주지 않는다.
    const approved = (await checkout.requestPayment(request)) as unknown as {
      paymentKey: string;
      amount: { value: number };
    };
    return { paymentKey: approved.paymentKey, amount: approved.amount.value };
  } catch (error) {
    if (!NO_WINDOW.includes(codeOf(error))) throw error;
  }
  const back = `${location.origin}/payment`;
  const stayed = reloadWhenBack();
  try {
    await checkout.requestPayment({
      ...request,
      successUrl: back,
      failUrl: back,
    });
    return await untilLeft();
  } catch (error) {
    stayed();
    throw error;
  }
}

/** 토스에서 뒤로 오면 브라우저가 떠날 때의 화면을 그대로 되살려, 끝나지 않는 '주문하는 중'에 멈춘다. 떠나지 못했으면 돌려준 것을 부른다. */
function reloadWhenBack() {
  const reload = ({ persisted }: PageTransitionEvent) => {
    if (persisted) location.reload();
  };
  addEventListener("pageshow", reload);
  return () => removeEventListener("pageshow", reload);
}

/** SDK는 주소를 바꾸고 바로 끝난다. 화면이 정말 넘어가면 끝나지 않고, 넘어가지 못하면 던져서 다시 누를 수 있게 한다. */
function untilLeft() {
  return new Promise<never>((_, fail) => {
    const left = () => clearTimeout(timer);
    const timer = setTimeout(() => {
      removeEventListener("pagehide", left);
      // 끝낸 주문을 결제하러 뒤늦게 넘어가지 않게 한다.
      window.stop();
      fail(new Error("토스 화면으로 넘어가지 못했어요."));
    }, LEAVE_MS);
    addEventListener("pagehide", left, { once: true });
  });
}
