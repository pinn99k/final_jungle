package com.tcomuse.broadcast;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 화면에 보일 값을 여러 표에서 모아 읽는다. */
@Repository
class BroadcastQuery {

    private final JdbcClient jdbc;

    BroadcastQuery(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record LiveRow(
            long id,
            String title,
            String hostNickname,
            Instant startedAt,
            String productName,
            String productImageUrl,
            Integer productPrice) {}

    record MineRow(
            long id,
            String title,
            BroadcastStatus status,
            Instant scheduledAt,
            Instant startedAt) {}

    record OptionRow(
            long productId,
            String name,
            String imageUrl,
            int price,
            long optionId,
            String color,
            String size,
            int stock) {}

    record ReportRow(long visitorCount, long orderCount, long salesAmount) {}

    /** 상품은 지금 소개하는 것이고, 아직 없으면 소개할 순서의 첫 상품이다. */
    List<LiveRow> live() {
        return jdbc.sql(
                        """
                        SELECT b.id, b.title, m.nickname AS host_nickname, b.started_at,
                               p.name AS product_name, p.image_url AS product_image_url,
                               p.price AS product_price
                        FROM broadcasts b
                        JOIN members m ON m.id = b.host_id
                        LEFT JOIN LATERAL (
                            SELECT product_id FROM broadcast_events
                            WHERE broadcast_id = b.id AND type = 'PRODUCT_CHANGED'
                            ORDER BY id DESC LIMIT 1) now_showing ON TRUE
                        LEFT JOIN LATERAL (
                            SELECT product_id FROM broadcast_products
                            WHERE broadcast_id = b.id
                            ORDER BY position LIMIT 1) first_up ON TRUE
                        LEFT JOIN products p
                            ON p.id = COALESCE(now_showing.product_id, first_up.product_id)
                        WHERE b.status = 'LIVE'
                        ORDER BY b.started_at DESC LIMIT 100
                        """)
                .query(LiveRow.class)
                .list();
    }

    List<MineRow> mine(long memberId) {
        return jdbc.sql(
                        """
                        SELECT id, title, status, scheduled_at, started_at
                        FROM broadcasts
                        WHERE host_id = :memberId OR company_id = :memberId
                        ORDER BY id DESC LIMIT 100
                        """)
                .param("memberId", memberId)
                .query(MineRow.class)
                .list();
    }

    String hostNickname(long broadcastId) {
        return jdbc.sql(
                        """
                        SELECT m.nickname FROM broadcasts b JOIN members m ON m.id = b.host_id
                        WHERE b.id = :broadcastId
                        """)
                .param("broadcastId", broadcastId)
                .query(String.class)
                .single();
    }

    List<OptionRow> products(long broadcastId) {
        return jdbc.sql(
                        """
                        SELECT p.id AS product_id, p.name, p.image_url, p.price,
                               o.id AS option_id, o.color, o.size, o.stock
                        FROM broadcast_products bp
                        JOIN products p ON p.id = bp.product_id
                        JOIN product_options o ON o.product_id = p.id
                        WHERE bp.broadcast_id = :broadcastId
                        ORDER BY bp.position, o.id
                        """)
                .param("broadcastId", broadcastId)
                .query(OptionRow.class)
                .list();
    }

    boolean hasProduct(long broadcastId, long productId) {
        return jdbc.sql(
                        """
                        SELECT EXISTS (SELECT 1 FROM broadcast_products
                            WHERE broadcast_id = :broadcastId AND product_id = :productId)
                        """)
                .param("broadcastId", broadcastId)
                .param("productId", productId)
                .query(Boolean.class)
                .single();
    }

    /** 자기 방송이 아니면 비어 있다. 구매 수와 금액은 주문을 직접 세어 주문과 어긋나지 않는다(결정 #142). */
    Optional<ReportRow> report(long broadcastId, long memberId, boolean admin) {
        return jdbc.sql(
                        """
                        SELECT
                            (SELECT count(*) FROM broadcast_events
                             WHERE broadcast_id = b.id AND type = 'ENTERED') AS visitor_count,
                            (SELECT count(*) FROM orders
                             WHERE broadcast_id = b.id) AS order_count,
                            (SELECT COALESCE(sum(total_amount), 0) FROM orders
                             WHERE broadcast_id = b.id) AS sales_amount
                        FROM broadcasts b
                        WHERE b.id = :broadcastId
                          AND (:admin OR b.host_id = :memberId OR b.company_id = :memberId)
                        """)
                .param("broadcastId", broadcastId)
                .param("memberId", memberId)
                .param("admin", admin)
                .query(ReportRow.class)
                .optional();
    }
}
