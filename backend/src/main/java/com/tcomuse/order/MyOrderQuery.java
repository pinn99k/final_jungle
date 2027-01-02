package com.tcomuse.order;

import com.tcomuse.order.MyOrderResponse.Broadcast;
import com.tcomuse.order.MyOrderResponse.Item;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 산 사람이 자기 주문을 읽는다(R-807). 결제가 끝난 것만 나온다. 모든 조회에 산 사람의 번호가 들어가 남의 주문은 없는 주문과 같다. */
@Repository
class MyOrderQuery {

    private static final String SELECT =
            """
            SELECT o.id, o.ordered_at, o.total_amount,
                   (SELECT max(c.canceled_at) FROM order_cancellations c WHERE c.order_id = o.id)
                       AS canceled_at,
                   (SELECT coalesce(sum(r.amount), 0) FROM refunds r
                    WHERE r.order_id = o.id AND r.refunded_at IS NULL) AS refunding_amount
            FROM orders o
            WHERE o.buyer_id = :buyer AND o.status = 'PAID'
            """;

    private record OrderRow(
            long id, Instant orderedAt, Instant canceledAt, int refundingAmount, int totalAmount) {}

    private record ItemRow(
            long orderId,
            long id,
            long productId,
            String name,
            String optionName,
            String imageUrl,
            int unitPrice,
            int quantity,
            int canceledQuantity,
            Long broadcastId,
            String broadcastTitle,
            String hostNickname,
            boolean paid,
            Long sellerId,
            String sellerName,
            String carrier,
            String trackingNumber) {}

    private final JdbcClient jdbc;

    MyOrderQuery(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** {@code before}보다 먼저 산 주문을 최근 것부터. 읽는 사이에 새로 사도 같은 주문이 두 번 나오지 않는다. */
    List<MyOrderResponse> findBefore(long buyerId, long before, int limit) {
        return withItems(
                jdbc.sql(SELECT + "AND o.id < :before ORDER BY o.id DESC LIMIT :limit")
                        .param("buyer", buyerId)
                        .param("before", before)
                        .param("limit", limit)
                        .query(OrderRow.class)
                        .list());
    }

    Optional<MyOrderResponse> find(long buyerId, long orderId) {
        return withItems(
                        jdbc.sql(SELECT + "AND o.id = :id")
                                .param("buyer", buyerId)
                                .param("id", orderId)
                                .query(OrderRow.class)
                                .list())
                .stream()
                .findFirst();
    }

    private List<MyOrderResponse> withItems(List<OrderRow> orders) {
        if (orders.isEmpty()) {
            return List.of();
        }
        Map<Long, List<Item>> items =
                jdbc
                        .sql(
                                """
                                SELECT i.order_id, i.id, p.id AS product_id, i.product_name AS name,
                                       i.option_name, p.image_url, i.unit_price, i.quantity,
                                       i.canceled_quantity,
                                       b.id AS broadcast_id, b.title AS broadcast_title,
                                       host.nickname AS host_nickname,
                                       pay.order_id IS NOT NULL AS paid, s.carrier, s.tracking_number,
                                       seller.id AS seller_id, seller.nickname AS seller_name
                                FROM order_items i
                                JOIN product_options o ON o.id = i.option_id
                                JOIN products p ON p.id = o.product_id
                                LEFT JOIN payments pay ON pay.order_id = i.order_id AND pay.status = 'PAID'
                                LEFT JOIN members seller ON seller.id = p.company_id AND seller.withdrawn_at IS NULL
                                LEFT JOIN order_shipments s ON s.order_id = i.order_id AND s.company_id = p.company_id
                                LEFT JOIN broadcasts b ON b.id = i.broadcast_id
                                LEFT JOIN members host ON host.id = b.host_id
                                WHERE i.order_id IN (:orders)
                                ORDER BY i.id
                                """)
                        .param("orders", orders.stream().map(OrderRow::id).toList())
                        .query(ItemRow.class)
                        // 바로 stream()을 부르면 닫을 때까지 DB 연결을 돌려주지 않는다.
                        .list()
                        .stream()
                        .collect(
                                Collectors.groupingBy(
                                        ItemRow::orderId,
                                        Collectors.mapping(
                                                row ->
                                                        new Item(
                                                                row.id(),
                                                                row.productId(),
                                                                row.name(),
                                                                row.optionName(),
                                                                row.imageUrl(),
                                                                row.unitPrice(),
                                                                row.quantity(),
                                                                row.canceledQuantity(),
                                                                broadcastOf(row),
                                                                shippingOf(row),
                                                                row.paid() && row.sellerId() != null
                                                                        ? new MyOrderResponse
                                                                                .InquirySeller(
                                                                                row.sellerId(),
                                                                                row.sellerName())
                                                                        : null),
                                                Collectors.toList())));
        return orders.stream()
                .map(row ->
                        new MyOrderResponse(
                                row.id(),
                                row.orderedAt(),
                                row.canceledAt(),
                                row.totalAmount(),
                                canceledAmount(items.get(row.id())),
                                row.refundingAmount(),
                                items.get(row.id())))
                .toList();
    }

    private static MyOrderResponse.Shipping shippingOf(ItemRow row) {
        if (!row.paid() || row.canceledQuantity() == row.quantity()) {
            return null;
        }
        return new MyOrderResponse.Shipping(
                row.trackingNumber() == null ? "PREPARING" : "SHIPPED",
                row.carrier(),
                row.trackingNumber());
    }

    private static Broadcast broadcastOf(ItemRow row) {
        return row.broadcastId() == null
                ? null
                : new Broadcast(row.broadcastId(), row.broadcastTitle(), row.hostNickname());
    }

    /** 산 금액을 넘지 않으니 주문의 합계처럼 {@code int}에 들어간다. */
    private static int canceledAmount(List<Item> items) {
        return items.stream().mapToInt(item -> item.unitPrice() * item.canceledQuantity()).sum();
    }
}
