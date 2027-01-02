package com.tcomuse.broadcast;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class BroadcastComparisonService {
    record Comparison(List<Host> hosts, List<Product> products) {}

    record Host(
            String name,
            boolean selfHosted,
            long broadcastCount,
            long recordedCount,
            BigDecimal averageVisitors,
            BigDecimal averageOrders,
            long averageSales) {}

    record Product(
            long productId,
            String name,
            long broadcastCount,
            BigDecimal averageQuantity,
            BigDecimal averageOrders,
            long averageSales) {}

    private static final String VISIBLE =
            """
            WITH visible AS (
                SELECT id, host_id FROM broadcasts
                WHERE status = 'ENDED' AND NOT trial AND (
                    (:role = 'COMPANY' AND company_id = :member)
                    OR (:role = 'SHOWHOST' AND host_id = :member)
                )
            )
            """;

    private final JdbcClient jdbc;

    BroadcastComparisonService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // 종료 직후 주문이 추가돼도 두 표를 같은 시점에서 읽는다.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    Comparison get(CurrentMember me) {
        return switch (me.role()) {
            case COMPANY -> new Comparison(hosts(me), products(me));
            case SHOWHOST -> new Comparison(List.of(), products(me));
            default -> throw new BusinessException(ErrorCode.FORBIDDEN);
        };
    }

    private JdbcClient.StatementSpec scoped(CurrentMember me, String query) {
        return jdbc.sql(VISIBLE + query).param("role", me.role().name()).param("member", me.id());
    }

    private List<Host> hosts(CurrentMember me) {
        // 첫 입장 기록이 없는 방송은 시청자 평균에서만 뺀다. 주문이 없거나 모두 취소된 방송은 0건으로 포함한다.
        return scoped(
                        me,
                        """
                        , audience AS (
                            SELECT e.broadcast_id, count(*) AS visitors
                            FROM broadcast_events e JOIN visible b ON b.id = e.broadcast_id
                            WHERE e.type = 'ENTERED' GROUP BY e.broadcast_id
                        ), sales AS (
                            SELECT i.broadcast_id, count(DISTINCT i.order_id) AS orders,
                                   sum(i.unit_price::bigint * (i.quantity - i.canceled_quantity)) AS amount
                            FROM order_items i JOIN visible b ON b.id = i.broadcast_id
                            JOIN orders o ON o.id = i.order_id AND o.status = 'PAID'
                            WHERE i.canceled_quantity < i.quantity
                            GROUP BY i.broadcast_id
                        )
                        SELECT m.nickname AS name, m.role = 'COMPANY' AS self_hosted,
                               count(*) AS broadcast_count, count(a.visitors) AS recorded_count,
                               round(avg(a.visitors), 1) AS average_visitors,
                               round(avg(coalesce(s.orders, 0)), 1) AS average_orders,
                               round(avg(coalesce(s.amount, 0)))::bigint AS average_sales
                        FROM visible b JOIN members m ON m.id = b.host_id
                        LEFT JOIN audience a ON a.broadcast_id = b.id
                        LEFT JOIN sales s ON s.broadcast_id = b.id
                        GROUP BY m.id ORDER BY broadcast_count DESC, m.nickname, m.id
                        """)
                .query(Host.class)
                .list();
    }

    private List<Product> products(CurrentMember me) {
        // 소개를 반복해도 한 방송이다. 소개 여부만 확인하고 주문은 해당 방송 전체에서 센다.
        return scoped(
                        me,
                        """
                        , sales AS (
                            SELECT i.broadcast_id, opt.product_id, count(DISTINCT i.order_id) AS orders,
                                   sum(i.quantity - i.canceled_quantity) AS quantity,
                                   sum(i.unit_price::bigint * (i.quantity - i.canceled_quantity)) AS amount
                            FROM visible b JOIN order_items i ON i.broadcast_id = b.id
                            JOIN orders o ON o.id = i.order_id AND o.status = 'PAID'
                            JOIN product_options opt ON opt.id = i.option_id
                            WHERE i.canceled_quantity < i.quantity
                            GROUP BY i.broadcast_id, opt.product_id
                        )
                        SELECT p.id AS product_id, p.name, count(*) AS broadcast_count,
                               round(avg(coalesce(s.quantity, 0)), 1) AS average_quantity,
                               round(avg(coalesce(s.orders, 0)), 1) AS average_orders,
                               round(avg(coalesce(s.amount, 0)))::bigint AS average_sales
                        FROM visible b JOIN broadcast_products bp ON bp.broadcast_id = b.id
                        JOIN products p ON p.id = bp.product_id
                        LEFT JOIN sales s ON s.broadcast_id = b.id AND s.product_id = bp.product_id
                        WHERE :role = 'COMPANY' OR EXISTS (
                            SELECT 1 FROM broadcast_events e
                            WHERE e.broadcast_id = b.id AND e.product_id = bp.product_id
                              AND e.type = 'PRODUCT_CHANGED'
                        )
                        GROUP BY p.id ORDER BY broadcast_count DESC, p.name, p.id
                        """)
                .query(Product.class)
                .list();
    }
}
