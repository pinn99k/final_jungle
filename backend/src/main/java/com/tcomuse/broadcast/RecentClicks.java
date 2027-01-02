package com.tcomuse.broadcast;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class RecentClicks {
    private final JdbcClient jdbc;

    RecentClicks(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<ReactionCount> counts(long broadcastId, Instant now) {
        return jdbc.sql(
                        """
                        SELECT product_id, type, count(DISTINCT visitor_id) AS visitor_count
                        FROM broadcast_clicks
                        WHERE broadcast_id = :id AND occurred_at > :since AND occurred_at <= :now
                          AND type IN ('PRODUCT_CLICKED', 'SCENE_VIEWED')
                        GROUP BY product_id, type
                        HAVING count(DISTINCT visitor_id) >= :minimum
                        ORDER BY product_id, type
                        """)
                .param("id", broadcastId)
                .param("since", Timestamp.from(now.minus(ReactionCount.WINDOW)))
                .param("now", Timestamp.from(now))
                .param("minimum", ReactionCount.MIN_VISITORS)
                .query(ReactionCount.class)
                .list();
    }
}
