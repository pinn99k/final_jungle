package com.tcomuse.broadcast;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tcomuse.broadcast.AiScript.Question;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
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

    /** AI가 진행하고 있거나 곧 진행할 방송. 아직 켜지 않았으면 {@code startedAt}이 {@code null}이다. */
    record Hosted(long broadcastId, long companyId, Instant startedAt, boolean trial) {}

    /** 방송에 올라온 글. */
    record Said(long id, String nickname, String body) {}

    /** 방송에서 팔린 주문. 상품은 처음 담은 것이다. */
    record Sold(long orderId, long productId) {}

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
                            (broadcast_id, company_id, request_id, starts_at, next_try_at, created_at)
                        VALUES (:broadcast, :company, :request, :startsAt, :now, :now)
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
                // 바로 stream()을 부르면 닫을 때까지 DB 연결을 돌려주지 않는다.
                .list()
                .stream()
                .collect(Collectors.toMap(AiBroadcast::broadcastId, Function.identity()));
    }

    void answer(long broadcastId, List<Question> questions, Instant now) {
        jdbc.sql(
                        """
                        UPDATE ai_broadcasts
                        SET questions = :questions::jsonb, answered_at = :now, next_try_at = :now
                        WHERE broadcast_id = :broadcast
                        """)
                .param("broadcast", broadcastId)
                .param("questions", write(questions))
                .param("now", Timestamp.from(now))
                .update();
    }

    /** AI가 할 일이 있는 방송 하나를 집는다. {@code until}까지는 다른 서버가 집지 못한다. */
    Optional<AiBroadcast> claim(Instant now, Instant until) {
        return jdbc.sql(
                        """
                        UPDATE ai_broadcasts SET next_try_at = :until
                        WHERE broadcast_id = (
                            SELECT broadcast_id FROM ai_broadcasts
                            WHERE next_try_at <= :now AND script IS NULL
                              AND (questions IS NULL OR answered_at IS NOT NULL)
                            ORDER BY next_try_at LIMIT 1
                            FOR UPDATE SKIP LOCKED)
                        RETURNING *
                        """)
                .param("now", Timestamp.from(now))
                .param("until", Timestamp.from(until))
                .query(this::read)
                .optional();
    }

    /** 물을 것이 없으면 답을 기다리지 않고 대본을 쓰는 단계로 간다. */
    void ask(long broadcastId, List<Question> questions, Instant now) {
        jdbc.sql(
                        """
                        UPDATE ai_broadcasts
                        SET questions = :questions::jsonb, answered_at = :answered,
                            failed_tries = 0, next_try_at = :now
                        WHERE broadcast_id = :broadcast AND questions IS NULL
                        """)
                .param("broadcast", broadcastId)
                .param("questions", write(questions))
                .param(
                        "answered",
                        questions.isEmpty() ? Timestamp.from(now) : null,
                        Types.TIMESTAMP)
                .param("now", Timestamp.from(now))
                .update();
    }

    void write(long broadcastId, AiScript script) {
        jdbc.sql(
                        """
                        UPDATE ai_broadcasts SET script = :script::jsonb, failed_tries = 0
                        WHERE broadcast_id = :broadcast AND script IS NULL
                        """)
                .param("broadcast", broadcastId)
                .param("script", write(script))
                .update();
    }

    void retryAt(long broadcastId, int failedTries, Instant at) {
        jdbc.sql(
                        """
                        UPDATE ai_broadcasts SET failed_tries = :failed, next_try_at = :at
                        WHERE broadcast_id = :broadcast
                        """)
                .param("broadcast", broadcastId)
                .param("failed", failedTries)
                .param("at", Timestamp.from(at))
                .update();
    }

    /** 대본을 버리고 AI가 다시 쓰게 한다. */
    void discardScript(long broadcastId, Instant now) {
        jdbc.sql(
                        """
                        UPDATE ai_broadcasts SET script = NULL, next_try_at = :now
                        WHERE broadcast_id = :broadcast
                        """)
                .param("broadcast", broadcastId)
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

    /** 켜지 않은 방송을 지운다. 켜기 전이라 채팅, 주문, 방송 기록은 없다. */
    void remove(long broadcastId) {
        // 찾은 결과에서 이 방송을 골랐다고 막 적는 것을 기다리고, 지우는 동안 새로 적지 못하게 한다.
        jdbc.sql("SELECT id FROM broadcasts WHERE id = :broadcast FOR UPDATE")
                .param("broadcast", broadcastId)
                .query(Long.class)
                .single();
        List.of(
                        """
                        UPDATE search_logs SET chosen_broadcast_id = NULL, chosen_at = NULL
                        WHERE chosen_broadcast_id = :broadcast
                        """,
                        // 담은 상품은 그대로 두고 어느 방송에서 담았는지만 비운다.
                        "UPDATE cart_items SET broadcast_id = NULL WHERE broadcast_id = :broadcast",
                        "DELETE FROM timeline_settings WHERE broadcast_id = :broadcast",
                        "DELETE FROM ai_broadcasts WHERE broadcast_id = :broadcast",
                        "DELETE FROM broadcast_products WHERE broadcast_id = :broadcast",
                        "DELETE FROM broadcasts WHERE id = :broadcast")
                .forEach(sql -> jdbc.sql(sql).param("broadcast", broadcastId).update());
    }

    /**
     * 승인했고 켤 때가 된 방송. {@code since}보다 앞의 것은 놓친 것이라 빼고 준다.
     *
     * @param all {@code false}이면 시험 방송만 준다
     */
    List<Due> findDue(boolean all, Instant since, Instant now) {
        return jdbc.sql(
                        """
                        SELECT a.broadcast_id, a.company_id
                        FROM ai_broadcasts a JOIN broadcasts b ON b.id = a.broadcast_id
                        WHERE a.approved_at IS NOT NULL AND b.status = 'SCHEDULED'
                          AND a.starts_at BETWEEN :since AND :now AND (:all OR b.trial)
                        ORDER BY a.starts_at
                        """)
                .param("all", all)
                .param("since", Timestamp.from(since))
                .param("now", Timestamp.from(now))
                .query(Due.class)
                .list();
    }

    /**
     * 진행 중이거나 {@code until} 전에 켤 방송. {@code since}보다 앞에 켰어야 할 것은 놓친 것이라 뺀다.
     *
     * @param all {@code false}이면 시험 방송만 준다
     */
    List<Hosted> findHosted(boolean all, Instant since, Instant until) {
        return jdbc.sql(
                        """
                        SELECT a.broadcast_id, a.company_id, b.started_at, b.trial
                        FROM ai_broadcasts a JOIN broadcasts b ON b.id = a.broadcast_id
                        WHERE (:all OR b.trial)
                          AND (b.status = 'LIVE' AND a.script IS NOT NULL
                               OR b.status = 'SCHEDULED' AND a.approved_at IS NOT NULL
                                  AND a.starts_at BETWEEN :since AND :until)
                        ORDER BY a.broadcast_id
                        """)
                .param("all", all)
                .param("since", Timestamp.from(since))
                .param("until", Timestamp.from(until))
                .query((row, number) ->
                        new Hosted(
                                row.getLong("broadcast_id"),
                                row.getLong("company_id"),
                                instant(row, "started_at"),
                                row.getBoolean("trial")))
                .list();
    }

    boolean isAi(long broadcastId) {
        return jdbc.sql(
                        "SELECT EXISTS (SELECT 1 FROM ai_broadcasts WHERE broadcast_id = :broadcast)")
                .param("broadcast", broadcastId)
                .query(Boolean.class)
                .single();
    }

    /** {@code after}번 뒤에 올라온 글을 {@code most}개까지. 먼저 온 것이 앞에 온다. */
    List<Said> findChats(long broadcastId, long after, int most) {
        return jdbc.sql(
                        """
                        SELECT c.id, m.nickname, c.body
                        FROM chat_messages c JOIN members m ON m.id = c.member_id
                        WHERE c.broadcast_id = :broadcast AND c.id > :after
                        ORDER BY c.id
                        LIMIT :most
                        """)
                .param("broadcast", broadcastId)
                .param("after", after)
                .param("most", most)
                .query(Said.class)
                .list();
    }

    long findLastChatId(long broadcastId) {
        return jdbc.sql(
                        "SELECT COALESCE(max(id), 0) FROM chat_messages WHERE broadcast_id = :broadcast")
                .param("broadcast", broadcastId)
                .query(Long.class)
                .single();
    }

    int countEntered(long broadcastId) {
        return jdbc.sql(
                        """
                        SELECT count(*) FROM broadcast_events
                        WHERE broadcast_id = :broadcast AND type = 'ENTERED'
                        """)
                .param("broadcast", broadcastId)
                .query(Integer.class)
                .single();
    }

    /** 누가 마지막으로 보고 있던 때. 아무도 본 적이 없으면 비어 있다. */
    Optional<Instant> findLastWatchedAt(long broadcastId) {
        return jdbc.sql(
                        """
                        SELECT max(COALESCE(left_at, last_seen_at)) AS at FROM viewing_intervals
                        WHERE broadcast_id = :broadcast
                        """)
                .param("broadcast", broadcastId)
                .query((row, number) -> Optional.ofNullable(instant(row, "at")))
                .single();
    }

    /** {@code since} 뒤에 결제까지 끝난 주문. 한 번에 여러 가지를 샀어도 하나이고, 상품은 처음 담은 것이다. */
    List<Sold> findSold(long broadcastId, Instant since) {
        return jdbc.sql(
                        """
                        SELECT DISTINCT ON (o.id) o.id AS order_id, p.product_id
                        FROM order_items i
                        JOIN orders o ON o.id = i.order_id AND o.status = 'PAID'
                        JOIN product_options p ON p.id = i.option_id
                        LEFT JOIN payments pay ON pay.order_id = o.id
                        WHERE i.broadcast_id = :broadcast
                          AND COALESCE(pay.paid_at, o.ordered_at) >= :since
                        ORDER BY o.id, i.id
                        """)
                .param("broadcast", broadcastId)
                .param("since", Timestamp.from(since))
                .query(Sold.class)
                .list();
    }

    private AiBroadcast read(ResultSet row, int number) throws SQLException {
        String questions = row.getString("questions");
        String script = row.getString("script");
        return new AiBroadcast(
                row.getLong("broadcast_id"),
                row.getLong("company_id"),
                row.getTimestamp("starts_at").toInstant(),
                questions == null ? null : parse(questions, QUESTIONS),
                instant(row, "answered_at"),
                script == null ? null : parse(script, SCRIPT),
                instant(row, "approved_at"),
                row.getInt("failed_tries"),
                row.getTimestamp("created_at").toInstant());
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
