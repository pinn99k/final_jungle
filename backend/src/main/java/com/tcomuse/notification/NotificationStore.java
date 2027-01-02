package com.tcomuse.notification;

import com.tcomuse.auth.ActiveMembers;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class NotificationStore {

    private final JdbcClient jdbc;

    NotificationStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * 이 사람들에게 알림을 넣는 다른 저장이 끝날 때까지 기다린다. 번호는 저장이 끝나기 전에 정해져서, 기다리지 않으면 앞 번호가 뒤 번호보다 늦게 나타난다. 그러면
     * 화면에 뜬 뒤 번호까지 읽을 때 보지 못한 앞 번호도 읽은 것이 된다. 회원을 가리키기만 하는 저장은 막지 않는 잠금이다.
     */
    void lockReceivers(List<Long> memberIds) {
        jdbc.sql(
                        """
                        SELECT id FROM members WHERE id = ANY(:members::bigint[])
                        ORDER BY id -- 여럿을 함께 잠그는 두 곳이 서로를 기다리다 멈추지 않게 한다.
                        FOR NO KEY UPDATE
                        """)
                .param("members", memberIds.toArray(Long[]::new))
                .query(Long.class)
                .list();
    }

    /** 이미 같은 알림을 받은 사람, 탈퇴한 사람, 시간이 지난 임시 계정은 건너뛴다. 읽은 알림이 다시 안 읽음이 되지 않는다. */
    void add(NotificationKind kind, long targetId, String message, List<Long> memberIds) {
        jdbc.sql(
                        """
                        INSERT INTO notifications (member_id, kind, target_id, message, created_at)
                        SELECT member_id, :kind, :target, :message, now()
                        FROM unnest(:members::bigint[]) AS receiver (member_id)
                        JOIN members m ON m.id = receiver.member_id AND %s
                        ON CONFLICT (member_id, kind, target_id) DO NOTHING
                        """
                                .formatted(ActiveMembers.CAN_WRITE))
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
