import { tokenOf } from "./auth";
import { ApiError, PAYMENT_TIMEOUT_MS, post } from "./client";
import type { Order } from "./orders";

/**
 * 우리 서버가 만든 결제 번호의 모양인가. 휴대폰에서는 이 번호가 주소에 적혀 돌아오고, 주소는 누구나 바꿔 적을 수 있다.
 * `../auth/logout?` 같은 것을 그대로 이어 붙이면 로그인한 사람의 이름으로 엉뚱한 요청이 나간다.
 */
export const isPaymentId = (id: string) =>
  /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(id);

function pathOf(id: string, action: "confirm" | "abandon") {
  if (!isPaymentId(id)) {
    throw new ApiError("VALIDATION_ERROR", "잘못된 결제 번호예요.");
  }
  return `/payments/${encodeURIComponent(id)}/${action}`;
}

/** 토스 창에서 확인을 마친 결제의 승인을 부탁한다. 이때 결제된다. 같은 것을 다시 보내도 한 번만 결제된다. */
export async function confirmPayment(
  buyerId: number,
  id: string,
  approved: { paymentKey: string; amount: number },
) {
  const path = pathOf(id, "confirm");
  const token = await tokenOf(buyerId);
  return post<Order>(path, approved, token, { timeoutMs: PAYMENT_TIMEOUT_MS });
}

/** 결제하지 않고 그만둔다. 잡아 둔 재고가 바로 풀리고, 장바구니에서 산 것이면 다시 담긴다. */
export async function abandonPayment(buyerId: number, id: string) {
  const path = pathOf(id, "abandon");
  const token = await tokenOf(buyerId);
  return post<null>(path, undefined, token);
}
