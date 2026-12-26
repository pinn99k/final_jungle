package com.tcomuse.broadcast;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 방송에서 일어난 일을 한 줄씩 더한다. 고치거나 지우는 기능은 두지 않는다(결정 #142). */
@Repository
class BroadcastEventStore {

    private final JdbcClient jdbc;

    BroadcastEventStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 지금 소개하는 상품. {@code eventId}는 나중에 바꾼 것일수록 크다. */
    record CurrentProduct(long productId, long eventId, long offsetMs) {}

    void started(long broadcastId, Instant now) {
        add(broadcastId, "STARTED", now, 0, null);
    }

    void ended(long broadcastId, Instant now, long offsetMs) {
        add(broadcastId, "ENDED", now, offsetMs, null);
    }

    CurrentProduct productChanged(long broadcastId, long productId, Instant now, long offsetMs) {
        long eventId = add(broadcastId, "PRODUCT_CHANGED", now, offsetMs, productId);
        return new CurrentProduct(productId, eventId, offsetMs);
    }

    /** 같은 브라우저가 다시 들어오면 새로 적지 않는다. */
    void entered(long broadcastId, UUID visitorId, Long memberId, Instant now, long offsetMs) {
        jdbc.sql(
                        """
                        INSERT INTO broadcast_events
                            (broadcast_id, type, occurred_at, offset_ms, visitor_id, member_id)
                        VALUES (:broadcastId, 'ENTERED', :now, :offsetMs, :visitorId, :memberId)
                        ON CONFLICT (broadcast_id, visitor_id) WHERE type = 'ENTERED' DO NOTHING
                        """)
                .param("broadcastId", broadcastId)
                .param("now", Timestamp.from(now))
                .param("offsetMs", offsetMs)
                .param("visitorId", visitorId)
                .param("memberId", memberId, Types.BIGINT)
                .update();
    }

    Optional<CurrentProduct> currentProduct(long broadcastId) {
        return jdbc.sql(
                        """
                        SELECT product_id, id AS event_id, offset_ms
                        FROM broadcast_events
                        WHERE broadcast_id = :broadcastId AND type = 'PRODUCT_CHANGED'
                        ORDER BY id DESC LIMIT 1
                        """)
                .param("broadcastId", broadcastId)
                .query(CurrentProduct.class)
                .optional();
    }

    private long add(long broadcastId, String type, Instant now, long offsetMs, Long productId) {
        return jdbc.sql(
                        """
                        INSERT INTO broadcast_events
                            (broadcast_id, type, occurred_at, offset_ms, product_id)
                        VALUES (:broadcastId, :type, :now, :offsetMs, :productId)
                        RETURNING id
                        """)
                .param("broadcastId", broadcastId)
                .param("type", type)
                .param("now", Timestamp.from(now))
                .param("offsetMs", offsetMs)
                .param("productId", productId, Types.BIGINT)
                .query(Long.class)
                .single();
    }
}
