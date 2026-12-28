package com.tcomuse.order;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class OrderStore {

    private final JdbcClient jdbc;

    OrderStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record SavedOrder(
            long orderId,
            Long broadcastId,
            int totalAmount,
            Instant orderedAt,
            Instant canceledAt) {}

    record SavedItem(long optionId, int quantity) {}

    record ShownStock(long broadcastId, long optionId, int stock) {}

    record OptionPrice(long optionId, long productId, String productName, int price) {}

    Optional<SavedOrder> find(long buyerId, UUID requestId) {
        return jdbc.sql(
                        """
                        SELECT id AS order_id, broadcast_id, total_amount, ordered_at, canceled_at
                        FROM orders WHERE buyer_id = :buyerId AND request_id = :requestId
                        """)
                .param("buyerId", buyerId)
                .param("requestId", requestId)
                .query(SavedOrder.class)
                .optional();
    }

    List<SavedItem> items(long orderId) {
        return jdbc.sql("SELECT option_id, quantity FROM order_items WHERE order_id = :orderId")
                .param("orderId", orderId)
                .query(SavedItem.class)
                .list();
    }

    List<OptionPrice> prices(Set<Long> optionIds) {
        return jdbc.sql(
                        """
                        SELECT o.id AS option_id, p.id AS product_id, p.name AS product_name, p.price
                        FROM product_options o JOIN products p ON p.id = o.product_id
                        WHERE o.id IN (:optionIds)
                        """)
                .param("optionIds", optionIds)
                .query(OptionPrice.class)
                .list();
    }

    /** 이 방송에 나오는 상품이 몇 개인지. 방송과 상관없는 상품이 리포트에 섞이지 않게 한다. */
    int countInBroadcast(long broadcastId, Set<Long> productIds) {
        return jdbc.sql(
                        """
                        SELECT count(*) FROM broadcast_products
                        WHERE broadcast_id = :broadcastId AND product_id IN (:productIds)
                        """)
                .param("broadcastId", broadcastId)
                .param("productIds", productIds)
                .query(Integer.class)
                .single();
    }

    /**
     * 같은 요청 번호의 주문이 이미 있으면 비어 있다.
     *
     * <p>두 요청이 같은 순간에 오면 나중 것은 앞선 것이 끝날 때까지 여기서 기다린다. 앞선 것이 실패해 되돌려지면 나중 것이 저장된다.
     */
    Optional<Long> add(
            long buyerId,
            UUID requestId,
            Long broadcastId,
            Long offsetMs,
            int totalAmount,
            Instant now) {
        return jdbc.sql(
                        """
                        INSERT INTO orders
                            (buyer_id, request_id, broadcast_id, offset_ms, total_amount, ordered_at)
                        VALUES (:buyerId, :requestId, :broadcastId, :offsetMs, :totalAmount, :now)
                        ON CONFLICT (buyer_id, request_id) DO NOTHING
                        RETURNING id
                        """)
                .param("buyerId", buyerId)
                .param("requestId", requestId)
                .param("broadcastId", broadcastId, Types.BIGINT)
                .param("offsetMs", offsetMs, Types.BIGINT)
                .param("totalAmount", totalAmount)
                .param("now", Timestamp.from(now))
                .query(Long.class)
                .optional();
    }

    /** 이름과 가격을 옮겨 적는다. 나중에 상품이 바뀌어도 살 때의 값이 남는다. */
    void addItem(long orderId, OptionPrice option, int quantity) {
        jdbc.sql(
                        """
                        INSERT INTO order_items
                            (order_id, option_id, product_name, unit_price, quantity)
                        VALUES (:orderId, :optionId, :productName, :unitPrice, :quantity)
                        """)
                .param("orderId", orderId)
                .param("optionId", option.optionId())
                .param("productName", option.productName())
                .param("unitPrice", option.price())
                .param("quantity", quantity)
                .update();
    }

    /**
     * 남아 있을 때만 줄인다. 줄이지 못했으면 거짓.
     *
     * <p>같은 옵션을 사는 요청은 앞선 것이 끝날 때까지 기다린 뒤 바뀐 재고로 조건을 다시 본다. 재고를 먼저 읽고 나중에 줄이면 여럿이 같은 재고를 보고 함께 사게
     * 된다.
     */
    boolean takeStock(long optionId, int quantity) {
        return jdbc.sql(
                                """
                                UPDATE product_options SET stock = stock - :quantity
                                WHERE id = :optionId AND stock >= :quantity
                                """)
                        .param("optionId", optionId)
                        .param("quantity", quantity)
                        .update()
                == 1;
    }

    /** 이 사람의 주문이고 아직 취소하지 않았을 때만 취소한다. 취소하지 못했으면 거짓. */
    boolean cancel(long buyerId, long orderId, Instant now) {
        return jdbc.sql(
                                """
                                UPDATE orders SET canceled_at = :now
                                WHERE id = :orderId AND buyer_id = :buyerId AND canceled_at IS NULL
                                """)
                        .param("orderId", orderId)
                        .param("buyerId", buyerId)
                        .param("now", Timestamp.from(now))
                        .update()
                == 1;
    }

    void returnStock(long optionId, int quantity) {
        jdbc.sql("UPDATE product_options SET stock = stock + :quantity WHERE id = :optionId")
                .param("optionId", optionId)
                .param("quantity", quantity)
                .update();
    }

    /** 이 옵션들의 지금 재고를, 그 상품이 나오는 방송마다 한 줄씩. 방송 중이거나 {@code orderedIn}에 든 방송만 본다. */
    List<ShownStock> stocksShown(Set<Long> optionIds, Set<Long> orderedIn) {
        return jdbc.sql(
                        """
                        SELECT b.id AS broadcast_id, o.id AS option_id, o.stock
                        FROM product_options o
                        JOIN broadcast_products bp ON bp.product_id = o.product_id
                        JOIN broadcasts b ON b.id = bp.broadcast_id
                        WHERE o.id IN (:optionIds)
                          AND (b.status = 'LIVE' OR b.id = ANY(:orderedIn))
                        ORDER BY b.id, o.id
                        """)
                .param("optionIds", optionIds)
                // 비어 있을 수 있다. IN은 빈 목록을 받지 못한다.
                .param("orderedIn", orderedIn.toArray(Long[]::new))
                .query(ShownStock.class)
                .list();
    }
}
