package com.tcomuse.like;

import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class LikeStore {

    private final JdbcClient jdbc;

    LikeStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 이미 눌렀으면 처음 누른 때를 그대로 둔다. */
    void add(long broadcastId, long memberId, Instant at) {
        jdbc.sql(
                        """
                        INSERT INTO broadcast_likes (broadcast_id, member_id, liked_at)
                        VALUES (:broadcastId, :memberId, :at)
                        ON CONFLICT DO NOTHING
                        """)
                .param("broadcastId", broadcastId)
                .param("memberId", memberId)
                .param("at", Timestamp.from(at))
                .update();
    }

    void remove(long broadcastId, long memberId) {
        jdbc.sql(
                        """
                        DELETE FROM broadcast_likes
                        WHERE broadcast_id = :broadcastId AND member_id = :memberId
                        """)
                .param("broadcastId", broadcastId)
                .param("memberId", memberId)
                .update();
    }

    boolean exists(long broadcastId, long memberId) {
        return jdbc.sql(
                        """
                        SELECT EXISTS (SELECT 1 FROM broadcast_likes
                            WHERE broadcast_id = :broadcastId AND member_id = :memberId)
                        """)
                .param("broadcastId", broadcastId)
                .param("memberId", memberId)
                .query(Boolean.class)
                .single();
    }

    long count(long broadcastId) {
        return jdbc.sql("SELECT count(*) FROM broadcast_likes WHERE broadcast_id = :broadcastId")
                .param("broadcastId", broadcastId)
                .query(Long.class)
                .single();
    }
}
