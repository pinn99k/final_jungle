package com.tcomuse.broadcast;

import com.tcomuse.broadcast.LiveBroadcastResponse.Product;
import com.tcomuse.global.category.ProductCategory;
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

    /** 최근에 켠 방송이 앞에 온다. 상품은 마지막으로 소개한 것이고, 아직 소개하지 않았으면 첫 상품이다. */
    List<LiveBroadcastResponse> findAll() {
        return jdbc.sql(
                        """
                        SELECT b.id, b.title, b.started_at, host.nickname,
                               p.name AS product_name, p.image_url, p.price,
                               ARRAY(SELECT DISTINCT %s
                                     FROM broadcast_products bp
                                     JOIN published_products each ON each.id = bp.product_id
                                     JOIN product_kinds k ON k.id = each.kind_id
                                     WHERE bp.broadcast_id = b.id
                                     ORDER BY 1) AS categories,
                               ARRAY(SELECT DISTINCT each.kind_id
                                     FROM broadcast_products bp
                                     JOIN published_products each ON each.id = bp.product_id
                                     WHERE bp.broadcast_id = b.id AND each.kind_id IS NOT NULL
                                     ORDER BY 1) AS kind_ids
                        FROM broadcasts b
                        JOIN members host ON host.id = b.host_id
                        LEFT JOIN published_products p ON p.id = COALESCE(
                            (SELECT e.product_id FROM broadcast_events e
                             WHERE e.broadcast_id = b.id AND e.product_id IS NOT NULL
                             ORDER BY e.id DESC LIMIT 1),
                            (SELECT bp.product_id FROM broadcast_products bp JOIN published_products first_product ON first_product.id = bp.product_id
                             WHERE bp.broadcast_id = b.id
                             ORDER BY bp.position LIMIT 1))
                        WHERE b.status = 'LIVE' AND NOT b.trial
                        ORDER BY b.started_at DESC, b.id DESC
                        """
                                .formatted(ProductCategory.OF_KIND))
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
                        : new Product(productName, row.getString("image_url"), row.getInt("price")),
                List.of((String[]) row.getArray("categories").getArray()),
                List.of((Long[]) row.getArray("kind_ids").getArray()));
    }
}
