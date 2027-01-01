package com.tcomuse.ailine;

import com.tcomuse.ailine.LineResult.Reason;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** AI가 하려다 막힌 말. 문장은 여기에만 남긴다. */
@Repository
class BlockedLineStore {

    /**
     * @param productId 상품과 상관없는 말이었으면 {@code null}이다
     * @param stage 막은 단계
     * @param fact 어긋난 상품 정보의 이름. 상품 정보와 달라 막은 것에만 있다
     */
    record BlockedLine(
            long id,
            Long productId,
            String text,
            int stage,
            Reason reason,
            String fact,
            Instant createdAt) {}

    private final JdbcClient jdbc;

    BlockedLineStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 이 방송의 것으로 남길 수 있는지. 없는 방송이면 {@code false}다. */
    boolean canStore(long broadcastId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM broadcasts WHERE id = :id)")
                .param("id", broadcastId)
                .query(Boolean.class)
                .single();
    }

    long add(AiLine line, LineResult result, Instant at) {
        return jdbc.sql(
                        """
                        INSERT INTO blocked_lines
                            (broadcast_id, product_id, text, stage, reason, fact, created_at)
                        VALUES (:broadcast, :product, :text, :stage, :reason, :fact, :at)
                        RETURNING id
                        """)
                .param("broadcast", line.broadcastId())
                .param("product", line.productId(), Types.BIGINT)
                .param("text", line.text())
                .param("stage", result.stage())
                .param("reason", result.reason().name())
                .param("fact", result.fact(), Types.VARCHAR)
                .param("at", Timestamp.from(at))
                .query(Long.class)
                .single();
    }

    /** 막은 순서대로. */
    List<BlockedLine> findAll(long broadcastId) {
        return jdbc.sql(
                        """
                        SELECT id, product_id, text, stage, reason, fact, created_at
                        FROM blocked_lines WHERE broadcast_id = :broadcast ORDER BY id
                        """)
                .param("broadcast", broadcastId)
                .query((row, number) ->
                        new BlockedLine(
                                row.getLong("id"),
                                row.getObject("product_id", Long.class),
                                row.getString("text"),
                                row.getInt("stage"),
                                Reason.valueOf(row.getString("reason")),
                                row.getString("fact"),
                                row.getTimestamp("created_at").toInstant()))
                .list();
    }
}
