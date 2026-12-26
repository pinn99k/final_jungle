package com.tcomuse.broadcast;

import com.tcomuse.broadcast.LiveBroadcastResponse.Product;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 첫 화면에 보일 방송 중인 방송을 회원, 상품과 함께 한 번에 읽는다. */
@Repository
class LiveBroadcastQuery {

    private final JdbcClient jdbc;

    LiveBroadcastQuery(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 최근에 켠 방송이 앞에 온다. 상품은 지금 소개하는 것이고, 아직 소개하지 않았으면 첫 상품이다. */
    List<LiveBroadcastResponse> findAll() {
        return jdbc.sql(
                        """
                        SELECT b.id, b.title, b.started_at, host.nickname,
                               p.name AS product_name, p.image_url, p.price
                        FROM broadcasts b
                        JOIN members host ON host.id = b.host_id
                        LEFT JOIN products p ON p.id = COALESCE(
                            (SELECT e.product_id FROM broadcast_events e
                             WHERE e.broadcast_id = b.id AND e.type = 'PRODUCT_CHANGED'
                             ORDER BY e.id DESC LIMIT 1),
                            (SELECT bp.product_id FROM broadcast_products bp
                             WHERE bp.broadcast_id = b.id
                             ORDER BY bp.position LIMIT 1))
                        WHERE b.status = 'LIVE'
                        ORDER BY b.started_at DESC, b.id DESC
                        """)
                .query((row, number) -> read(row))
                .list();
    }

    private static LiveBroadcastResponse read(ResultSet row) throws SQLException {
        String productName = row.getString("product_name");
        return new LiveBroadcastResponse(
                row.getLong("id"),
                row.getString("title"),
                row.getString("nickname"),
                row.getTimestamp("started_at").toInstant(),
                productName == null
                        ? null
                        : new Product(
                                productName, row.getString("image_url"), row.getInt("price")));
    }
}
