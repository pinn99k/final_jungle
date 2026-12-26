package com.tcomuse.chat;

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

    /** {@code clientId}는 쓴 사람의 화면이 자기 글을 알아보는 번호다. */
    record Chat(long id, UUID clientId, String nickname, String body, long offsetMs) {}

    /** 같은 {@code clientId}로 다시 오면 새로 적지 않는다. */
    void add(
            long broadcastId, long memberId, UUID clientId, String body, Instant now, long offset) {
        jdbc.sql(
                        """
                        INSERT INTO chat_messages
                            (broadcast_id, member_id, client_id, body, sent_at, offset_ms)
                        VALUES (:broadcastId, :memberId, :clientId, :body, :now, :offset)
                        ON CONFLICT (member_id, client_id) DO NOTHING
                        """)
                .param("broadcastId", broadcastId)
                .param("memberId", memberId)
                .param("clientId", clientId)
                .param("body", body)
                .param("now", Timestamp.from(now))
                .param("offset", offset)
                .update();
    }

    Optional<Chat> find(long broadcastId, long memberId, UUID clientId) {
        return jdbc.sql(
                        """
                        SELECT c.id, c.client_id, m.nickname, c.body, c.offset_ms
                        FROM chat_messages c JOIN members m ON m.id = c.member_id
                        WHERE c.broadcast_id = :broadcastId
                          AND c.member_id = :memberId AND c.client_id = :clientId
                        """)
                .param("broadcastId", broadcastId)
                .param("memberId", memberId)
                .param("clientId", clientId)
                .query(Chat.class)
                .optional();
    }

    /** {@code afterId}보다 뒤의 글 가운데 최근 것부터 {@code limit}개. 오래된 글이 앞에 온다. */
    List<Chat> recent(long broadcastId, long afterId, int limit) {
        return jdbc.sql(
                        """
                        SELECT * FROM (
                            SELECT c.id, c.client_id, m.nickname, c.body, c.offset_ms
                            FROM chat_messages c JOIN members m ON m.id = c.member_id
                            WHERE c.broadcast_id = :broadcastId AND c.id > :afterId
                            ORDER BY c.id DESC LIMIT :limit) recent
                        ORDER BY id
                        """)
                .param("broadcastId", broadcastId)
                .param("afterId", afterId)
                .param("limit", limit)
                .query(Chat.class)
                .list();
    }
}
