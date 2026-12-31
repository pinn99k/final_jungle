package com.tcomuse.order;

import java.time.Instant;
import java.util.UUID;

/**
 * 주문의 답.
 *
 * @param payment 결제창을 여는 데 쓸 것. 결제가 끝난 주문이면 {@code null}이다
 */
record OrderResponse(long orderId, int totalAmount, Instant orderedAt, ToPay payment) {

    /**
     * @param id 토스에 주문 번호로 보내는 값. 결제를 마치거나 그만둘 때 우리 서버에도 이것으로 말한다
     * @param clientKey 토스 창을 여는 공개된 키
     * @param payUntil 이때까지 재고를 잡아 둔다
     */
    record ToPay(UUID id, String clientKey, String orderName, Instant payUntil) {}
}
