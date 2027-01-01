package com.tcomuse.order;

import com.tcomuse.order.SellerOrder.Item;
import com.tcomuse.order.SellerOrder.Status;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class SellerOrderStore {
    private static final String ORDERS =
            """
            SELECT o.id, o.ordered_at, s.prepared_at, s.carrier, s.tracking_number, s.shipped_at,
                   CASE WHEN bool_and(i.quantity = i.canceled_quantity) THEN 'CANCELED'
                        WHEN s.shipped_at IS NOT NULL THEN 'SHIPPED'
                        WHEN s.prepared_at IS NOT NULL THEN 'PREPARING'
                        ELSE 'NEW' END AS status
            FROM orders o
            JOIN payments pay ON pay.order_id = o.id AND pay.status = 'PAID'
            JOIN order_items i ON i.order_id = o.id
            JOIN product_options opt ON opt.id = i.option_id
            JOIN products p ON p.id = opt.product_id
            LEFT JOIN order_shipments s ON s.order_id = o.id AND s.company_id = p.company_id
            WHERE o.status = 'PAID' AND p.company_id = :company
            """;
    private static final String GROUP = " GROUP BY o.id, s.order_id, s.company_id ";

    private final JdbcClient jdbc;

    SellerOrderStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private record Row(
            long id,
            Instant orderedAt,
            Instant preparedAt,
            String carrier,
            String trackingNumber,
            Instant shippedAt,
            String status) {
        SellerOrder with(List<Item> items) {
            int subtotal = 0;
            int canceled = 0;
            for (Item item : items) {
                subtotal += item.unitPrice() * item.quantity();
                canceled += item.unitPrice() * item.canceledQuantity();
            }
            return new SellerOrder(
                    id,
                    orderedAt,
                    Status.valueOf(status),
                    subtotal,
                    canceled,
                    items,
                    preparedAt,
                    carrier,
                    trackingNumber,
                    shippedAt);
        }
    }

    List<SellerOrder> list(long companyId, Status status, long before, int limit) {
        // 주문을 묶기 전에 발송 상태로 좁힌다. 전량 취소는 준비 전과 후 모두 가능하다.
        String shipmentFilter =
                switch (status) {
                    case NEW -> " AND s.order_id IS NULL";
                    case PREPARING -> " AND s.order_id IS NOT NULL AND s.shipped_at IS NULL";
                    case SHIPPED -> " AND s.shipped_at IS NOT NULL";
                    case CANCELED -> "";
                };
        var rows =
                jdbc.sql(
                                ORDERS
                                        + " AND o.id < :before"
                                        + shipmentFilter
                                        + GROUP
                                        + """
                                        HAVING bool_and(i.quantity = i.canceled_quantity) = :canceled
                                        ORDER BY o.id DESC LIMIT :limit
                                        """)
                        .param("company", companyId)
                        .param("before", before)
                        .param("canceled", status == Status.CANCELED)
                        .param("limit", limit)
                        .query(Row.class)
                        .list();
        return withItems(companyId, rows);
    }

    Optional<SellerOrder> find(long companyId, long id) {
        var rows =
                jdbc.sql(ORDERS + " AND o.id = :id" + GROUP)
                        .param("company", companyId)
                        .param("id", id)
                        .query(Row.class)
                        .list();
        return withItems(companyId, rows).stream().findFirst();
    }

    private record Line(
            long orderId,
            long id,
            String name,
            String optionName,
            int unitPrice,
            int quantity,
            int canceledQuantity) {
        Item item() {
            return new Item(id, name, optionName, unitPrice, quantity, canceledQuantity);
        }
    }

    /** 주문 번호만으로 읽으면 다른 판매자의 상품도 함께 나온다. */
    private List<SellerOrder> withItems(long companyId, List<Row> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, List<Item>> items =
                jdbc
                        .sql(
                                """
                                SELECT i.order_id, i.id, i.product_name AS name, i.option_name,
                                       i.unit_price, i.quantity, i.canceled_quantity
                                FROM order_items i
                                JOIN product_options opt ON opt.id = i.option_id
                                JOIN products p ON p.id = opt.product_id
                                WHERE p.company_id = :company AND i.order_id IN (:orders)
                                ORDER BY i.id
                                """)
                        .param("company", companyId)
                        .param("orders", rows.stream().map(Row::id).toList())
                        .query(Line.class)
                        .list()
                        .stream()
                        .collect(
                                Collectors.groupingBy(
                                        Line::orderId,
                                        Collectors.mapping(Line::item, Collectors.toList())));
        return rows.stream().map(row -> row.with(items.get(row.id()))).toList();
    }

    /** 구매자 취소와 같은 주문 행을 잠근다. 타사의 주문은 잠그지도 않는다. */
    boolean lock(long companyId, long id) {
        return jdbc.sql(
                        """
                        SELECT o.id FROM orders o
                        JOIN payments pay ON pay.order_id = o.id AND pay.status = 'PAID'
                        WHERE o.id = :id AND o.status = 'PAID' AND EXISTS (
                            SELECT 1 FROM order_items i
                            JOIN product_options opt ON opt.id = i.option_id
                            JOIN products p ON p.id = opt.product_id
                            WHERE i.order_id = o.id AND p.company_id = :company
                        ) FOR NO KEY UPDATE OF o
                        """)
                .param("company", companyId)
                .param("id", id)
                .query(Long.class)
                .optional()
                .isPresent();
    }

    void prepare(long companyId, long id) {
        jdbc.sql(
                        """
                        INSERT INTO order_shipments (order_id, company_id, prepared_at)
                        VALUES (:id, :company, clock_timestamp())
                        """)
                .param("company", companyId)
                .param("id", id)
                .update();
    }

    void ship(long companyId, long id, ShipmentRequest request) {
        jdbc.sql(
                        """
                        UPDATE order_shipments
                        SET carrier = :carrier, tracking_number = :tracking, shipped_at = clock_timestamp()
                        WHERE order_id = :id AND company_id = :company AND shipped_at IS NULL
                        """)
                .param("company", companyId)
                .param("id", id)
                .param("carrier", request.carrier())
                .param("tracking", request.trackingNumber())
                .update();
    }
}
