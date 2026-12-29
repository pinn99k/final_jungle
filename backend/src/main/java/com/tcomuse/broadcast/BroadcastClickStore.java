package com.tcomuse.broadcast;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * 누름과 장면 보기를 더하기만 한다. 고치거나 지우는 기능은 두지 않는다.
 *
 * <p>{@link BroadcastEventStore}에 적지 않는다. 거기서 상품 번호가 있는 마지막 줄이 '지금 소개하는 상품'이라, 손님이 누른 상품이 소개 중으로
 * 나온다.
 */
@Repository
class BroadcastClickStore {

    record Row(
            UUID id,
            long broadcastId,
            long productId,
            String type,
            UUID visitorId,
            Instant occurredAt,
            long offsetMs) {}

    private final JdbcTemplate jdbc;

    BroadcastClickStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * 이미 있는 번호는 건너뛴다. 1,000줄을 하나씩 실행하지 않게 칸마다 배열로 보내 한 번에 넣는다.
     *
     * <p>DB가 늦을 때 서버를 끄는 일까지 붙잡지 않게 시간을 제한한다.
     */
    @Transactional(timeout = 5)
    public void addAll(List<Row> rows) {
        jdbc.update(
                """
                INSERT INTO broadcast_clicks
                    (id, broadcast_id, product_id, type, visitor_id, occurred_at, offset_ms)
                SELECT * FROM unnest(?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (id) DO NOTHING
                """,
                statement -> {
                    setArray(statement, 1, "uuid", rows, Row::id);
                    setArray(statement, 2, "bigint", rows, Row::broadcastId);
                    setArray(statement, 3, "bigint", rows, Row::productId);
                    setArray(statement, 4, "text", rows, Row::type);
                    setArray(statement, 5, "uuid", rows, Row::visitorId);
                    // Timestamp는 시간대 없이 글자로 바뀐다. Instant는 UTC라고 함께 적힌다.
                    setArray(statement, 6, "timestamptz", rows, Row::occurredAt);
                    setArray(statement, 7, "bigint", rows, Row::offsetMs);
                });
    }

    private static void setArray(
            PreparedStatement statement,
            int index,
            String type,
            List<Row> rows,
            Function<Row, Object> column)
            throws SQLException {
        Object[] values = rows.stream().map(column).toArray();
        statement.setArray(index, statement.getConnection().createArrayOf(type, values));
    }
}
