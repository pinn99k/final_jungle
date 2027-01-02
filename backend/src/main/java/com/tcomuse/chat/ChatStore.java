package com.tcomuse.chat;

import com.tcomuse.auth.ActiveMembers;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class ChatStore {

    private final JdbcClient jdbc;

    ChatStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 새로 적었으면 true. 같은 사람이 같은 {@code clientId}로 다시 보내면 새로 적지 않는다. */
    boolean add(
            long broadcastId,
            long memberId,
            UUID clientId,
            String body,
            Instant at,
            long offsetMs) {
        return jdbc.sql(
                                """
                                INSERT INTO chat_messages
                                    (broadcast_id, member_id, client_id, body, sent_at, offset_ms)
                                VALUES (:broadcastId, :memberId, :clientId, :body, :at, :offsetMs)
                                ON CONFLICT (member_id, client_id) DO NOTHING
                                """)
                        .param("broadcastId", broadcastId)
                        .param("memberId", memberId)
                        .param("clientId", clientId)
                        .param("body", body)
                        .param("at", Timestamp.from(at))
                        .param("offsetMs", offsetMs)
                        .update()
                > 0;
    }

    Optional<ChatResponse> find(long broadcastId, long memberId, UUID clientId) {
        return jdbc.sql(
                        """
                        SELECT c.id, COALESCE(m.nickname, :withdrawn) AS nickname, c.body, c.offset_ms, i.product_id AS question_product_id
                        FROM chat_messages c JOIN members m ON m.id = c.member_id
                        LEFT JOIN product_inquiries i ON i.chat_id=c.id AND i.source='LIVE_CHAT'
                        WHERE c.broadcast_id = :broadcastId
                          AND c.member_id = :memberId AND c.client_id = :clientId
                        """)
                .param("broadcastId", broadcastId)
                .param("memberId", memberId)
                .param("clientId", clientId)
                .param("withdrawn", ActiveMembers.WITHDRAWN_NAME)
                .query(ChatResponse.class)
                .optional();
    }

    /** 한 사람이 {@code since} 뒤에 이 방송에 쓴 글. 오래된 글이 앞에 온다. {@code clientId}가 이미 저장한 글이면 비어 있다. */
    List<String> writtenSince(long broadcastId, long memberId, UUID clientId, Instant since) {
        return jdbc.sql(
                        """
                        SELECT body FROM chat_messages
                        WHERE broadcast_id = :broadcastId AND member_id = :memberId
                          AND sent_at > :since
                          AND NOT EXISTS (
                              SELECT 1 FROM chat_messages
                              WHERE member_id = :memberId AND client_id = :clientId)
                        ORDER BY sent_at, id
                        """)
                .param("broadcastId", broadcastId)
                .param("memberId", memberId)
                .param("clientId", clientId)
                .param("since", Timestamp.from(since))
                .query(String.class)
                .list();
    }

    /** 최근 {@code limit}개. 오래된 글이 앞에 온다. 번호는 {@code readerId}가 쓴 글에만 붙는다. */
    List<RecentChatResponse> recent(long broadcastId, Optional<Long> readerId, int limit) {
        return jdbc.sql(
                        """
                        SELECT * FROM (
                            SELECT c.id,
                                CASE WHEN c.member_id = CAST(:readerId AS bigint)
                                    THEN c.client_id END AS client_id,
                                COALESCE(m.nickname, :withdrawn) AS nickname, c.body, c.offset_ms, i.product_id AS question_product_id
                            FROM chat_messages c JOIN members m ON m.id = c.member_id
                        LEFT JOIN product_inquiries i ON i.chat_id=c.id AND i.source='LIVE_CHAT'
                            WHERE c.broadcast_id = :broadcastId
                            ORDER BY c.id DESC LIMIT :limit) recent
                        ORDER BY id
                        """)
                .param("broadcastId", broadcastId)
                .param("readerId", readerId.orElse(null))
                .param("limit", limit)
                .param("withdrawn", ActiveMembers.WITHDRAWN_NAME)
                .query(RecentChatResponse.class)
                .list();
    }
}
