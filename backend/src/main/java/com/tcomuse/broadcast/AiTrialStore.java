package com.tcomuse.broadcast;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 시험 방송을 저장하고 읽는다. */
@Repository
class AiTrialStore {

    /** 시험할 수 있는 상품. */
    record Choice(long id, String name, String imageUrl, int price) {}

    private static final String SELECT =
            """
            SELECT t.*, b.started_at, COALESCE(b.status = 'ENDED', false) AS closed,
                   COALESCE(a.script IS NOT NULL, false) AS written
            FROM ai_trials t
            LEFT JOIN broadcasts b ON b.id = t.broadcast_id
            LEFT JOIN ai_broadcasts a ON a.broadcast_id = t.broadcast_id
            """;

    private final JdbcClient jdbc;

    AiTrialStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 끝나지 않은 시험이 이미 있으면 적지 않고 {@code false}를 돌려준다. */
    boolean add(long broadcastId, long starterId, Instant now) {
        return jdbc.sql(
                                """
                                INSERT INTO ai_trials (broadcast_id, starter_id, created_at)
                                VALUES (:broadcast, :starter, :now)
                                ON CONFLICT DO NOTHING
                                """)
                        .param("broadcast", broadcastId)
                        .param("starter", starterId)
                        .param("now", Timestamp.from(now))
                        .update()
                == 1;
    }

    /** 끝나지 않은 시험. 많아야 하나다. */
    Optional<AiTrial> findOpen() {
        return jdbc.sql(SELECT + " WHERE t.ended_at IS NULL").query(this::read).optional();
    }

    Optional<AiTrial> findLast(long starterId) {
        return jdbc.sql(SELECT + " WHERE t.starter_id = :starter ORDER BY t.id DESC LIMIT 1")
                .param("starter", starterId)
                .query(this::read)
                .optional();
    }

    Optional<Long> findStarter(long broadcastId) {
        return jdbc.sql("SELECT starter_id FROM ai_trials WHERE broadcast_id = :broadcast")
                .param("broadcast", broadcastId)
                .query(Long.class)
                .optional();
    }

    void hear(long broadcastId, Instant at) {
        jdbc.sql(
                        """
                        UPDATE ai_trials SET first_sound_at = :at
                        WHERE broadcast_id = :broadcast AND first_sound_at IS NULL
                        """)
                .param("broadcast", broadcastId)
                .param("at", Timestamp.from(at))
                .update();
    }

    /** 이미 끝났으면 처음 끝난 때와 까닭을 그대로 두고 {@code false}를 돌려준다. */
    boolean end(long id, AiTrial.End reason, Instant now) {
        return jdbc.sql(
                                """
                                UPDATE ai_trials SET ended_at = :now, end_reason = :reason
                                WHERE id = :id AND ended_at IS NULL
                                """)
                        .param("id", id)
                        .param("reason", reason.name())
                        .param("now", Timestamp.from(now))
                        .update()
                == 1;
    }

    /** 이 기업들 가운데 팔 수 있는 상품이 있는 첫 기업. */
    Optional<Long> findCompany(List<String> emails) {
        return jdbc.sql(
                        """
                        SELECT m.id FROM members m
                        WHERE m.email = ANY(:emails) AND m.role = 'COMPANY'
                          AND EXISTS (SELECT 1 FROM published_products p
                                      JOIN product_options o ON o.product_id = p.id AND o.stock > 0
                                      WHERE p.company_id = m.id)
                        ORDER BY array_position(:emails, m.email::text) LIMIT 1
                        """)
                .param("emails", emails.toArray(String[]::new))
                .query(Long.class)
                .optional();
    }

    /** 남은 것이 있는 상품. 나중에 올린 것이 앞에 온다. */
    List<Choice> findChoices(long companyId, int most) {
        return jdbc.sql(
                        """
                        SELECT p.id, p.name, p.image_url, p.price FROM published_products p
                        WHERE p.company_id = :company
                          AND EXISTS (SELECT 1 FROM product_options o
                                      WHERE o.product_id = p.id AND o.stock > 0)
                        ORDER BY p.id DESC LIMIT :most
                        """)
                .param("company", companyId)
                .param("most", most)
                .query(Choice.class)
                .list();
    }

    private AiTrial read(ResultSet row, int number) throws SQLException {
        String reason = row.getString("end_reason");
        long broadcastId = row.getLong("broadcast_id");
        return new AiTrial(
                row.getLong("id"),
                row.wasNull() ? null : broadcastId,
                row.getLong("starter_id"),
                row.getTimestamp("created_at").toInstant(),
                instant(row, "first_sound_at"),
                instant(row, "ended_at"),
                reason == null ? null : AiTrial.End.valueOf(reason),
                instant(row, "started_at"),
                row.getBoolean("closed"),
                row.getBoolean("written"));
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        Timestamp at = row.getTimestamp(column);
        return at == null ? null : at.toInstant();
    }
}
