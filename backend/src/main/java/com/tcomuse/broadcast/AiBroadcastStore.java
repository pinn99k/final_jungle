package com.tcomuse.broadcast;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tcomuse.broadcast.AiScript.Question;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** AI에게 맡긴 방송을 저장하고 읽는다. */
@Repository
class AiBroadcastStore {

    private static final TypeReference<List<Question>> QUESTIONS = new TypeReference<>() {};

    private static final TypeReference<AiScript> SCRIPT = new TypeReference<>() {};

    /** 켤 때가 된 방송. */
    record Due(long broadcastId, long companyId) {}

    private final JdbcClient jdbc;
    private final ObjectMapper json;

    AiBroadcastStore(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    void add(long broadcastId, long companyId, UUID requestId, Instant startsAt, Instant now) {
        jdbc.sql(
                        """
                        INSERT INTO ai_broadcasts
                            (broadcast_id, company_id, request_id, starts_at, created_at)
                        VALUES (:broadcast, :company, :request, :startsAt, :now)
                        """)
                .param("broadcast", broadcastId)
                .param("company", companyId)
                .param("request", requestId)
                .param("startsAt", Timestamp.from(startsAt))
                .param("now", Timestamp.from(now))
                .update();
    }

    /** 이 요청으로 만든 방송. */
    Optional<AiBroadcast> findRequested(long companyId, UUID requestId) {
        return jdbc.sql(
                        "SELECT * FROM ai_broadcasts WHERE company_id = :company AND request_id = :request")
                .param("company", companyId)
                .param("request", requestId)
                .query(this::read)
                .optional();
    }

    Optional<AiBroadcast> find(long broadcastId) {
        return jdbc.sql("SELECT * FROM ai_broadcasts WHERE broadcast_id = :broadcast")
                .param("broadcast", broadcastId)
                .query(this::read)
                .optional();
    }

    /** 이 기업이 맡긴 방송. 방송 번호로 찾는다. */
    Map<Long, AiBroadcast> findAll(long companyId) {
        return jdbc
                .sql("SELECT * FROM ai_broadcasts WHERE company_id = :company")
                .param("company", companyId)
                .query(this::read)
                .stream()
                .collect(Collectors.toMap(AiBroadcast::broadcastId, Function.identity()));
    }

    void answer(long broadcastId, List<Question> questions, Instant now) {
        jdbc.sql(
                        """
                        UPDATE ai_broadcasts SET questions = :questions::jsonb, answered_at = :now
                        WHERE broadcast_id = :broadcast
                        """)
                .param("broadcast", broadcastId)
                .param("questions", write(questions))
                .param("now", Timestamp.from(now))
                .update();
    }

    void rewrite(long broadcastId, AiScript script) {
        jdbc.sql("UPDATE ai_broadcasts SET script = :script::jsonb WHERE broadcast_id = :broadcast")
                .param("broadcast", broadcastId)
                .param("script", write(script))
                .update();
    }

    void approve(long broadcastId, Instant startsAt, Instant now) {
        jdbc.sql(
                        """
                        UPDATE ai_broadcasts SET starts_at = :startsAt, approved_at = :now
                        WHERE broadcast_id = :broadcast
                        """)
                .param("broadcast", broadcastId)
                .param("startsAt", Timestamp.from(startsAt))
                .param("now", Timestamp.from(now))
                .update();
    }

    /** 승인했고 켤 때가 된 방송. {@code since}보다 앞의 것은 놓친 것이라 빼고 준다. */
    List<Due> findDue(Instant since, Instant now) {
        return jdbc.sql(
                        """
                        SELECT a.broadcast_id, a.company_id
                        FROM ai_broadcasts a JOIN broadcasts b ON b.id = a.broadcast_id
                        WHERE a.approved_at IS NOT NULL AND b.status = 'SCHEDULED'
                          AND a.starts_at BETWEEN :since AND :now
                        ORDER BY a.starts_at
                        """)
                .param("since", Timestamp.from(since))
                .param("now", Timestamp.from(now))
                .query(Due.class)
                .list();
    }

    private AiBroadcast read(ResultSet row, int number) throws SQLException {
        String questions = row.getString("questions");
        String script = row.getString("script");
        return new AiBroadcast(
                row.getLong("broadcast_id"),
                row.getTimestamp("starts_at").toInstant(),
                questions == null ? null : parse(questions, QUESTIONS),
                instant(row, "answered_at"),
                script == null ? null : parse(script, SCRIPT),
                instant(row, "approved_at"));
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        Timestamp at = row.getTimestamp(column);
        return at == null ? null : at.toInstant();
    }

    private <T> T parse(String text, TypeReference<T> type) {
        try {
            return json.readValue(text, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("저장된 대본을 읽지 못했습니다.", e);
        }
    }

    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("대본을 저장할 모양으로 바꾸지 못했습니다.", e);
        }
    }
}
