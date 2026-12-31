package com.tcomuse.order;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 결제와 환불의 표. 결제의 상태는 {@link #lock}으로 그 줄을 잠근 뒤에만 바꾼다. */
@Repository
class PaymentStore {

    private static final String SELECT =
            """
            SELECT p.order_id, p.toss_order_id, p.status, p.payment_key,
                   o.total_amount AS amount, p.failure, o.pay_until
            FROM payments p JOIN orders o ON o.id = p.order_id
            """;

    /**
     * 돌려줄 것 하나.
     *
     * @param requestId 손님이 취소할 때의 요청 번호
     * @param leftAmount 이 주문에서 지금까지 취소한 것을 모두 돌려준 뒤에 남을 금액
     * @param attempts 부탁했다가 돌려주지 못한 횟수
     */
    record Refund(
            long cancellationId,
            UUID requestId,
            String paymentKey,
            int amount,
            int leftAmount,
            int attempts) {}

    /** 부탁할 때가 된 환불을 골라, 다른 쪽이 함께 부탁하지 않게 다음에 부탁할 때를 미뤄 두고 준다. */
    private static final String CLAIM_REFUNDS =
            """
            WITH asking AS (
                UPDATE refunds SET asked_at = :now, next_ask_at = :askAgainAt
                WHERE cancellation_id IN (
                    SELECT r.cancellation_id
                    FROM refunds r JOIN order_cancellations c ON c.id = r.cancellation_id
                    WHERE r.refunded_at IS NULL AND r.failure IS NULL AND r.next_ask_at <= :now
                      %s
                    ORDER BY r.next_ask_at LIMIT 20
                    FOR NO KEY UPDATE OF r SKIP LOCKED)
                RETURNING cancellation_id, order_id, amount, attempts
            )
            SELECT a.cancellation_id, c.request_id, p.payment_key, a.amount, a.attempts,
                   o.total_amount
                       - (SELECT sum(r.amount) FROM refunds r WHERE r.order_id = a.order_id)
                       AS left_amount
            FROM asking a
            JOIN order_cancellations c ON c.id = a.cancellation_id
            JOIN payments p ON p.order_id = a.order_id
            JOIN orders o ON o.id = a.order_id
            """;

    private final JdbcClient jdbc;

    PaymentStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void add(long orderId, UUID tossOrderId) {
        jdbc.sql(
                        """
                        INSERT INTO payments (order_id, toss_order_id, status)
                        VALUES (:orderId, :tossOrderId, 'READY')
                        """)
                .param("orderId", orderId)
                .param("tossOrderId", tossOrderId)
                .update();
    }

    Optional<Payment> find(long orderId) {
        return jdbc.sql(SELECT + "WHERE p.order_id = :orderId")
                .param("orderId", orderId)
                .query(Payment.class)
                .optional();
    }

    /** 이 사람의 결제를 트랜잭션이 끝날 때까지 잠근다. 남의 것이면 비어 있다. */
    Optional<Payment> lock(long buyerId, UUID tossOrderId) {
        return jdbc.sql(
                        SELECT
                                + """
                                WHERE p.toss_order_id = :tossOrderId AND o.buyer_id = :buyerId
                                FOR NO KEY UPDATE OF p
                                """)
                .param("tossOrderId", tossOrderId)
                .param("buyerId", buyerId)
                .query(Payment.class)
                .optional();
    }

    Payment lock(long orderId) {
        return jdbc.sql(SELECT + "WHERE p.order_id = :orderId FOR NO KEY UPDATE OF p")
                .param("orderId", orderId)
                .query(Payment.class)
                .single();
    }

    /** 다른 쪽이 잠그고 있으면 기다리지 않고 비어 있는 것을 준다. */
    Optional<Payment> tryLock(long orderId) {
        return jdbc.sql(SELECT + "WHERE p.order_id = :orderId FOR NO KEY UPDATE OF p SKIP LOCKED")
                .param("orderId", orderId)
                .query(Payment.class)
                .optional();
    }

    /** 토스를 부르기 전에 적는다. 부른 뒤에 적으면, 그 사이에 서버가 꺼졌을 때 돈이 나간 것을 아무도 모른다. */
    void confirming(long orderId, String paymentKey, Instant now) {
        jdbc.sql(
                        """
                        UPDATE payments SET status = 'CONFIRMING', payment_key = :key, asked_at = :now
                        WHERE order_id = :orderId
                        """)
                .param("orderId", orderId)
                .param("key", paymentKey)
                .param("now", Timestamp.from(now))
                .update();
    }

    /** 토스에 물은 때를 바꾼다. 다음에 물을 때를 미루거나 앞당긴다. */
    void askedAt(long orderId, Instant askedAt) {
        jdbc.sql(
                        """
                        UPDATE payments SET asked_at = :askedAt
                        WHERE order_id = :orderId AND status = 'CONFIRMING'
                        """)
                .param("orderId", orderId)
                .param("askedAt", Timestamp.from(askedAt))
                .update();
    }

    void paid(long orderId, Instant now) {
        jdbc.sql(
                        """
                        UPDATE payments SET status = 'PAID', paid_at = :now
                        WHERE order_id = :orderId
                        """)
                .param("orderId", orderId)
                .param("now", Timestamp.from(now))
                .update();
    }

    void failed(long orderId, String failure) {
        jdbc.sql(
                        """
                        UPDATE payments SET status = 'FAILED', failure = :failure
                        WHERE order_id = :orderId
                        """)
                .param("orderId", orderId)
                .param("failure", failure)
                .update();
    }

    /** 결제하지 않은 채 시간이 지난 주문. 승인을 부탁한 것은 돈이 나갔을 수 있어 넣지 않는다. */
    List<Long> overdue(Instant now) {
        return jdbc.sql(
                        """
                        SELECT p.order_id FROM payments p JOIN orders o ON o.id = p.order_id
                        WHERE p.status = 'READY' AND o.pay_until <= :now
                        ORDER BY p.order_id LIMIT 100
                        """)
                .param("now", Timestamp.from(now))
                .query(Long.class)
                .list();
    }

    /** 승인을 부탁하고 {@code before}까지 답을 못 받은 결제. 물은 때를 지금으로 바꿔 다음 차례까지 다시 묻지 않는다. */
    List<Payment> unanswered(Instant before, Instant now) {
        return jdbc.sql(
                        """
                        WITH asking AS (
                            UPDATE payments SET asked_at = :now
                            WHERE order_id IN (
                                SELECT order_id FROM payments
                                WHERE status = 'CONFIRMING' AND asked_at <= :before
                                ORDER BY asked_at LIMIT 20
                                FOR NO KEY UPDATE SKIP LOCKED)
                            RETURNING order_id, toss_order_id, status, payment_key, failure
                        )
                        SELECT a.order_id, a.toss_order_id, a.status, a.payment_key,
                               o.total_amount AS amount, a.failure, o.pay_until
                        FROM asking a JOIN orders o ON o.id = a.order_id
                        """)
                .param("now", Timestamp.from(now))
                .param("before", Timestamp.from(before))
                .query(Payment.class)
                .list();
    }

    /** 취소한 만큼 돌려줄 것을 적는다. 결제가 생기기 전의 주문은 낸 돈이 없어 적지 않는다. */
    void addRefund(long cancellationId, long orderId, Instant now) {
        jdbc.sql(
                        """
                        INSERT INTO refunds
                            (cancellation_id, order_id, amount, asked_at, next_ask_at)
                        SELECT c.cancellation_id, p.order_id, sum(i.unit_price * c.quantity),
                               :now, :now
                        FROM order_cancellation_items c
                        JOIN order_items i ON i.id = c.order_item_id
                        JOIN payments p ON p.order_id = i.order_id
                        WHERE c.cancellation_id = :cancellationId AND p.order_id = :orderId
                        GROUP BY c.cancellation_id, p.order_id
                        """)
                .param("cancellationId", cancellationId)
                .param("orderId", orderId)
                .param("now", Timestamp.from(now))
                .update();
    }

    /** 이 취소의 환불을 내가 부탁할 차례면 준다. 다른 쪽이 이미 부탁하고 있거나 끝났으면 비어 있다. */
    Optional<Refund> claimRefund(long orderId, UUID requestId, Instant now, Instant askAgainAt) {
        return jdbc.sql(
                        CLAIM_REFUNDS.formatted(
                                "AND r.order_id = :orderId AND c.request_id = :requestId"))
                .param("orderId", orderId)
                .param("requestId", requestId)
                .param("now", Timestamp.from(now))
                .param("askAgainAt", Timestamp.from(askAgainAt))
                .query(Refund.class)
                .optional();
    }

    /** 돌려줬다는 답을 못 받아 다시 부탁할 때가 된 환불. */
    List<Refund> claimRefunds(Instant now, Instant askAgainAt) {
        return jdbc.sql(CLAIM_REFUNDS.formatted(""))
                .param("now", Timestamp.from(now))
                .param("askAgainAt", Timestamp.from(askAgainAt))
                .query(Refund.class)
                .list();
    }

    /** 그만두기로 한 뒤에 돌려줬다는 답이 늦게 와도 돌려준 것이다. */
    void refunded(long cancellationId, Instant now) {
        jdbc.sql(
                        """
                        UPDATE refunds SET refunded_at = :now, failure = NULL
                        WHERE cancellation_id = :cancellationId AND refunded_at IS NULL
                        """)
                .param("cancellationId", cancellationId)
                .param("now", Timestamp.from(now))
                .update();
    }

    void retryRefund(long cancellationId, Instant nextAskAt) {
        jdbc.sql(
                        """
                        UPDATE refunds SET attempts = attempts + 1, next_ask_at = :nextAskAt
                        WHERE cancellation_id = :cancellationId
                          AND refunded_at IS NULL AND failure IS NULL
                        """)
                .param("cancellationId", cancellationId)
                .param("nextAskAt", Timestamp.from(nextAskAt))
                .update();
    }

    /** 더 부탁하지 않는다. 돌려주지 못한 채로 남아 사람이 봐야 한다. */
    void refundFailed(long cancellationId, String failure) {
        jdbc.sql(
                        """
                        UPDATE refunds SET attempts = attempts + 1, failure = :failure
                        WHERE cancellation_id = :cancellationId
                          AND refunded_at IS NULL AND failure IS NULL
                        """)
                .param("cancellationId", cancellationId)
                .param("failure", failure)
                .update();
    }
}
