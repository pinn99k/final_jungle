package com.tcomuse.notification;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class NotificationStore {

    private final JdbcClient jdbc;

    NotificationStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 이미 같은 알림을 받은 사람은 건너뛴다. 읽은 알림이 다시 안 읽음이 되지 않는다. */
    void add(NotificationKind kind, long targetId, String message, List<Long> memberIds) {
        jdbc.sql(
                        """
                        INSERT INTO notifications (member_id, kind, target_id, message, created_at)
                        SELECT member_id, :kind, :target, :message, now()
                        FROM unnest(:members::bigint[]) AS receiver (member_id)
                        ORDER BY member_id -- 같은 알림을 함께 넣는 두 곳이 서로를 기다리다 멈추지 않게 한다.
                        ON CONFLICT (member_id, kind, target_id) DO NOTHING
                        """)
                .param("kind", kind.name())
                .param("target", targetId)
                .param("message", message)
                .param("members", memberIds.toArray(Long[]::new))
                .update();
    }

    /** {@code before}보다 먼저 온 알림을 최근 것부터. */
    List<NotificationResponse> findBefore(long memberId, long before, int limit) {
        return jdbc.sql(
                        """
                        SELECT id, kind, target_id, message, created_at, read_at IS NOT NULL AS read
                        FROM notifications
                        WHERE member_id = :member AND id < :before
                        ORDER BY id DESC LIMIT :limit
                        """)
                .param("member", memberId)
                .param("before", before)
                .param("limit", limit)
                .query(NotificationResponse.class)
                .list();
    }

    int countUnread(long memberId) {
        return jdbc.sql(
                        """
                        SELECT count(*) FROM notifications
                        WHERE member_id = :member AND read_at IS NULL
                        """)
                .param("member", memberId)
                .query(Integer.class)
                .single();
    }

    void readUpTo(long memberId, long upTo) {
        jdbc.sql(
                        """
                        UPDATE notifications SET read_at = now()
                        WHERE member_id = :member AND id <= :upTo AND read_at IS NULL
                        """)
                .param("member", memberId)
                .param("upTo", upTo)
                .update();
    }
}
