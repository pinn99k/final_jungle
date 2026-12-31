package com.tcomuse.order;

import java.time.Instant;
import java.util.UUID;

/**
 * 주문 하나의 결제.
 *
 * @param tossOrderId 화면과 토스가 이 결제를 부르는 번호
 * @param paymentKey 토스가 만든 결제 번호. 승인을 부탁하기 전이면 {@code null}이다
 * @param failure 결제되지 않은 까닭
 * @param payUntil 이때까지 재고를 잡아 둔다. 지나면 승인을 부탁하지 않는다
 */
record Payment(
        long orderId,
        UUID tossOrderId,
        Status status,
        String paymentKey,
        int amount,
        String failure,
        Instant payUntil) {

    enum Status {
        /** 손님이 결제하기를 기다린다. 돈은 나가지 않았고 재고를 잡고 있다. */
        READY,
        /** 토스에 승인을 부탁했다. 답을 들을 때까지 돈이 나갔는지 모른다. */
        CONFIRMING,
        PAID,
        /** 결제하지 않고 끝났다. 재고를 돌려놓았다. */
        FAILED
    }

    boolean isOverdue(Instant now) {
        return !now.isBefore(payUntil);
    }

    Payment confirming(String key) {
        return new Payment(orderId, tossOrderId, Status.CONFIRMING, key, amount, null, payUntil);
    }
}
