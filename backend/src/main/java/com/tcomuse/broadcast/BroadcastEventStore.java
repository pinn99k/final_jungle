package com.tcomuse.broadcast;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * 방송에서 일어난 일을 한 줄씩 더한다. 고치거나 지우는 기능은 두지 않는다(결정 #142).
 *
 * <p>모든 플로우가 여기로만 적는다. 방송 시각을 저마다 계산하면 리포트에서 순서가 어긋난다. 새 종류를 더할 때는 표의 제약(CHECK)과 {@code
 * docs/erd.md}도 함께 고친다.
 */
@Repository
public class BroadcastEventStore {

    private final JdbcClient jdbc;

    BroadcastEventStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void started(Broadcast broadcast, Instant at) {
        add(broadcast, "STARTED", at, null, null);
    }

    public void ended(Broadcast broadcast, Instant at) {
        add(broadcast, "ENDED", at, null, null);
    }

    /** 적은 줄의 번호를 돌려준다. 나중에 적은 것일수록 크다. */
    public long productChanged(Broadcast broadcast, long productId, Instant at) {
        return add(broadcast, "PRODUCT_CHANGED", at, productId, null);
    }

    /** 욕설이라 올리지 않은 글이 있었다. 글은 남기지 않는다(결정 #171). */
    public void chatBlocked(Broadcast broadcast, long memberId, Instant at) {
        add(broadcast, "CHAT_BLOCKED", at, null, memberId);
    }

    /** 소개하는 상품이 없어졌다고 적는다. */
    public long productCleared(Broadcast broadcast, Instant at) {
        return add(broadcast, "PRODUCT_CHANGED", at, null, null);
    }

    /** 같은 브라우저가 다시 들어오면 새로 적지 않는다. {@code memberId}는 로그인하지 않았으면 비운다. */
    public void entered(Broadcast broadcast, UUID visitorId, Long memberId, Instant at) {
        jdbc.sql(
                        """
                        INSERT INTO broadcast_events
                            (broadcast_id, type, occurred_at, offset_ms, visitor_id, member_id)
                        VALUES (:broadcastId, 'ENTERED', :at, :offsetMs, :visitorId, :memberId)
                        ON CONFLICT (broadcast_id, visitor_id) WHERE type = 'ENTERED' DO NOTHING
                        """)
                .param("broadcastId", broadcast.getId())
                .param("at", Timestamp.from(at))
                .param("offsetMs", broadcast.offsetMsAt(at))
                .param("visitorId", visitorId)
                .param("memberId", memberId, Types.BIGINT)
                .update();
    }

    private long add(Broadcast broadcast, String type, Instant at, Long productId, Long memberId) {
        return jdbc.sql(
                        """
                        INSERT INTO broadcast_events
                            (broadcast_id, type, occurred_at, offset_ms, product_id, member_id)
                        VALUES (:broadcastId, :type, :at, :offsetMs, :productId, :memberId)
                        RETURNING id
                        """)
                .param("broadcastId", broadcast.getId())
                .param("type", type)
                .param("at", Timestamp.from(at))
                .param("offsetMs", broadcast.offsetMsAt(at))
                .param("productId", productId, Types.BIGINT)
                .param("memberId", memberId, Types.BIGINT)
                .query(Long.class)
                .single();
    }
}
