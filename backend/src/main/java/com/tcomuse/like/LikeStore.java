package com.tcomuse.like;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.lang.Nullable;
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

    /** 수와 내가 눌렀는지를 한 번에 읽는다. 따로 읽으면 그 사이에 바뀌어 서로 맞지 않을 수 있다. */
    LikeResponse read(long broadcastId, @Nullable Long memberId) {
        return jdbc.sql(
                        """
                        SELECT count(*) AS count,
                               count(*) FILTER (WHERE member_id = :memberId) > 0 AS mine
                        FROM broadcast_likes WHERE broadcast_id = :broadcastId
                        """)
                .param("broadcastId", broadcastId)
                .param("memberId", memberId, Types.BIGINT)
                .query(LikeResponse.class)
                .single();
    }

    long count(long broadcastId) {
        return jdbc.sql("SELECT count(*) FROM broadcast_likes WHERE broadcast_id = :broadcastId")
                .param("broadcastId", broadcastId)
                .query(Long.class)
                .single();
    }
}
