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

/** 산 사람이 자기 주문을 읽는다(R-807). 모든 조회에 산 사람의 번호가 들어가 남의 주문은 없는 주문과 같다. */
@Repository
class MyOrderQuery {

    private static final String SELECT =
            """
            SELECT o.id, o.ordered_at, o.total_amount,
                   b.id AS broadcast_id, b.title AS broadcast_title, host.nickname AS host_nickname
            FROM orders o
            LEFT JOIN broadcasts b ON b.id = o.broadcast_id
            LEFT JOIN members host ON host.id = b.host_id
            WHERE o.buyer_id = :buyer
            """;

    private record OrderRow(
            long id,
            Instant orderedAt,
            int totalAmount,
            Long broadcastId,
            String broadcastTitle,
            String hostNickname) {}

    private record ItemRow(
            long orderId,
            long productId,
            String name,
            String optionName,
            String imageUrl,
            int unitPrice,
            int quantity) {}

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
                                SELECT i.order_id, p.id AS product_id, i.product_name AS name,
                                       i.option_name, p.image_url, i.unit_price, i.quantity
                                FROM order_items i
                                JOIN product_options o ON o.id = i.option_id
                                JOIN products p ON p.id = o.product_id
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
                                                                row.productId(),
                                                                row.name(),
                                                                row.optionName(),
                                                                row.imageUrl(),
                                                                row.unitPrice(),
                                                                row.quantity()),
                                                Collectors.toList())));
        return orders.stream()
                .map(row ->
                        new MyOrderResponse(
                                row.id(),
                                row.orderedAt(),
                                row.totalAmount(),
                                row.broadcastId() == null
                                        ? null
                                        : new Broadcast(
                                                row.broadcastId(),
                                                row.broadcastTitle(),
                                                row.hostNickname()),
                                items.get(row.id())))
                .toList();
    }
}
