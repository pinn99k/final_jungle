package com.tcomuse.broadcast;

import java.sql.Types;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class BroadcastReviewStore {

    private final JdbcClient jdbc;

    BroadcastReviewStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Optional<BroadcastReview> find(long broadcastId) {
        return jdbc.sql(
                        """
                        SELECT stars, message, created_at AS reviewed_at
                        FROM broadcast_reviews WHERE broadcast_id = :broadcast
                        """)
                .param("broadcast", broadcastId)
                .query(BroadcastReview.class)
                .optional();
    }

    /** 이미 있으면 처음 것을 그대로 둔다. */
    void add(long broadcastId, int stars, String message) {
        jdbc.sql(
                        """
                        INSERT INTO broadcast_reviews (broadcast_id, stars, message, created_at)
                        VALUES (:broadcast, :stars, :message, now())
                        ON CONFLICT (broadcast_id) DO NOTHING
                        """)
                .param("broadcast", broadcastId)
                .param("stars", stars)
                .param("message", message, Types.VARCHAR)
                .update();
    }

    /** 이 회원이 만들었거나 진행한 방송의 별점. 평가가 없는 방송은 빠진다. */
    Map<Long, Integer> starsOf(long memberId) {
        Map<Long, Integer> stars = new HashMap<>();
        jdbc.sql(
                        """
                        SELECT r.broadcast_id, r.stars
                        FROM broadcast_reviews r
                        JOIN broadcasts b ON b.id = r.broadcast_id
                        WHERE b.company_id = :member OR b.host_id = :member
                        """)
                .param("member", memberId)
                .query(row -> {
                    stars.put(row.getLong("broadcast_id"), row.getInt("stars"));
                });
        return stars;
    }
}
