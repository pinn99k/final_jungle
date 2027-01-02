package com.tcomuse.order;

import com.tcomuse.product.ProductOption;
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

    enum OrderStatus {
        /** 재고를 잡아 두고 결제를 기다린다. */
        PENDING,
        PAID,
        /** 결제하지 않고 끝났다. 재고를 돌려놓았다. */
        UNPAID
    }

    /** {@code canceled}는 산 것을 모두 취소했는지다. */
    record SavedOrder(
            long orderId,
            int totalAmount,
            Instant orderedAt,
            OrderStatus status,
            boolean canceled) {}

    /** 결제를 기다리며 잡아 둔 것 하나. */
    record HeldItem(
            long buyerId, boolean fromCart, long optionId, Long broadcastId, int quantity) {}

    record SavedItem(long optionId, Long broadcastId, int quantity) {}

    record ShownStock(long broadcastId, long optionId, int stock) {}

    record OptionPrice(
            long optionId, long productId, String productName, String optionName, int price) {}

    /**
     * 이 사람이 하던 주문이 끝날 때까지 기다린다. 트랜잭션이 끝나면 풀린다.
     *
     * <p>같은 요청이 처리되는 사이에 다시 오면 앞의 것이 아직 안 보인다. 그대로 가격이나 방송을 살피면, 앞의 것은 주문되는데 나중 것에는 '주문하지 않았다'고 답할
     * 수 있다.
     *
     * <p>탈퇴도 같은 줄을 잠근다. 이미 탈퇴했으면 거짓.
     */
    boolean waitForEarlierOrderOf(long buyerId) {
        return jdbc.sql(
                        """
                        SELECT id FROM members
                        WHERE id = :buyerId AND withdrawn_at IS NULL
                        FOR NO KEY UPDATE
                        """)
                .param("buyerId", buyerId)
                .query(Long.class)
                .optional()
                .isPresent();
    }

    Optional<SavedOrder> find(long buyerId, UUID requestId) {
        return jdbc.sql(
                        """
                        SELECT o.id AS order_id, o.total_amount, o.ordered_at, o.status,
                               NOT EXISTS (
                                   SELECT 1 FROM order_items i
                                   WHERE i.order_id = o.id AND i.canceled_quantity < i.quantity
                               ) AS canceled
                        FROM orders o WHERE o.buyer_id = :buyerId AND o.request_id = :requestId
                        """)
                .param("buyerId", buyerId)
                .param("requestId", requestId)
                .query(SavedOrder.class)
                .optional();
    }

    List<SavedItem> items(long orderId) {
        return jdbc.sql(
                        """
                        SELECT option_id, broadcast_id, quantity
                        FROM order_items WHERE order_id = :orderId
                        """)
                .param("orderId", orderId)
                .query(SavedItem.class)
                .list();
    }

    /** 판매 중지와 겹치면 먼저 상품을 잠근 쪽부터 처리한다. 가격 변경은 막지 않도록 중지의 FOR UPDATE와 충돌하는 KEY SHARE로 읽는다. */
    List<OptionPrice> prices(Set<Long> optionIds) {
        return jdbc.sql(
                        """
                        SELECT o.id AS option_id, p.id AS product_id, p.name AS product_name,
                               %s AS option_name, p.price
                        FROM product_options o JOIN published_products p ON p.id = o.product_id
                        WHERE o.id IN (:optionIds)
                        ORDER BY p.id FOR KEY SHARE OF p
                        """
                                .formatted(ProductOption.NAME))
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

    /** 결제를 기다리는 주문으로 적는다. {@code payUntil}까지 결제하지 않으면 끝난다. */
    long add(
            long buyerId,
            UUID requestId,
            int totalAmount,
            Instant now,
            Instant payUntil,
            boolean fromCart) {
        return jdbc.sql(
                        """
                        INSERT INTO orders
                            (buyer_id, request_id, total_amount, ordered_at, status, pay_until, from_cart)
                        VALUES (:buyerId, :requestId, :totalAmount, :now, 'PENDING', :payUntil, :fromCart)
                        RETURNING id
                        """)
                .param("payUntil", Timestamp.from(payUntil))
                .param("fromCart", fromCart)
                .param("buyerId", buyerId)
                .param("requestId", requestId)
                .param("totalAmount", totalAmount)
                .param("now", Timestamp.from(now))
                .query(Long.class)
                .single();
    }

    /** 이름과 가격을 옮겨 적는다. 나중에 상품이 바뀌어도 살 때의 값이 남는다. {@code offsetMs}는 그 방송의 어느 때 샀는지다. */
    void addItem(long orderId, OptionPrice option, int quantity, Long broadcastId, Long offsetMs) {
        jdbc.sql(
                        """
                        INSERT INTO order_items
                            (order_id, option_id, product_name, option_name, unit_price, quantity,
                             broadcast_id, offset_ms)
                        VALUES (:orderId, :optionId, :productName, :optionName, :unitPrice, :quantity,
                                :broadcastId, :offsetMs)
                        """)
                .param("orderId", orderId)
                .param("optionId", option.optionId())
                .param("productName", option.productName())
                .param("optionName", option.optionName(), Types.VARCHAR)
                .param("unitPrice", option.price())
                .param("quantity", quantity)
                .param("broadcastId", broadcastId, Types.BIGINT)
                .param("offsetMs", offsetMs, Types.BIGINT)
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

    void paid(long orderId) {
        jdbc.sql("UPDATE orders SET status = 'PAID' WHERE id = :orderId")
                .param("orderId", orderId)
                .update();
    }

    void unpaid(long orderId) {
        jdbc.sql("UPDATE orders SET status = 'UNPAID' WHERE id = :orderId")
                .param("orderId", orderId)
                .update();
    }

    OrderResponse paidOrder(long orderId) {
        return jdbc.sql("SELECT id, total_amount, ordered_at FROM orders WHERE id = :orderId")
                .param("orderId", orderId)
                .query((rs, row) ->
                        new OrderResponse(
                                rs.getLong("id"),
                                rs.getInt("total_amount"),
                                rs.getTimestamp("ordered_at").toInstant(),
                                null))
                .single();
    }

    /** 이 주문이 잡아 둔 것. 재고를 잠그는 순서인 옵션 번호대로다. */
    List<HeldItem> heldItems(long orderId) {
        return jdbc.sql(
                        """
                        SELECT o.buyer_id, o.from_cart, i.option_id, i.broadcast_id, i.quantity
                        FROM order_items i JOIN orders o ON o.id = i.order_id
                        WHERE i.order_id = :orderId ORDER BY i.option_id
                        """)
                .param("orderId", orderId)
                .query(HeldItem.class)
                .list();
    }

    /** 산 상품의 이름을 주문한 순서로. */
    List<String> productNames(long orderId) {
        return jdbc.sql(
                        "SELECT product_name FROM order_items WHERE order_id = :orderId ORDER BY id")
                .param("orderId", orderId)
                .query(String.class)
                .list();
    }

    /** 같은 주문의 취소가 겹치면 앞의 것이 끝날 때까지 기다린다. 없거나, 남의 것이거나, 결제하지 않은 주문이면 거짓. */
    boolean waitForEarlierCancellationOf(long buyerId, long orderId) {
        return jdbc.sql(
                        """
                        SELECT id FROM orders
                        WHERE id = :orderId AND buyer_id = :buyerId AND status = 'PAID'
                        FOR NO KEY UPDATE
                        """)
                .param("orderId", orderId)
                .param("buyerId", buyerId)
                .query(Long.class)
                .optional()
                .isPresent();
    }

    /** 같은 요청 번호의 취소가 이미 있으면 비어 있다. */
    Optional<Long> addCancellation(long orderId, UUID requestId, Instant now) {
        return jdbc.sql(
                        """
                        INSERT INTO order_cancellations (order_id, request_id, canceled_at)
                        VALUES (:orderId, :requestId, :now)
                        ON CONFLICT (order_id, request_id) DO NOTHING
                        RETURNING id
                        """)
                .param("orderId", orderId)
                .param("requestId", requestId)
                .param("now", Timestamp.from(now))
                .query(Long.class)
                .optional();
    }

    /** 이 요청 번호로 취소한 것. */
    List<CancelRequest.Item> canceledBy(long orderId, UUID requestId) {
        return jdbc.sql(
                        """
                        SELECT i.order_item_id, i.quantity
                        FROM order_cancellation_items i
                        JOIN order_cancellations c ON c.id = i.cancellation_id
                        WHERE c.order_id = :orderId AND c.request_id = :requestId
                        """)
                .param("orderId", orderId)
                .param("requestId", requestId)
                .query(CancelRequest.Item.class)
                .list();
    }

    /** 취소하고 그 옵션 번호를 준다. 이 주문의 것이 아니거나 남은 것보다 많으면 비어 있다. */
    Optional<Long> cancelItem(long cancellationId, long orderId, CancelRequest.Item item) {
        return jdbc.sql(
                        """
                        WITH canceled AS (
                            UPDATE order_items SET canceled_quantity = canceled_quantity + :quantity
                            WHERE id = :itemId AND order_id = :orderId
                              AND canceled_quantity + :quantity <= quantity
                              AND NOT EXISTS (
                                  SELECT 1 FROM product_options opt
                                  JOIN products p ON p.id = opt.product_id
                                  JOIN order_shipments s ON s.company_id = p.company_id
                                  WHERE opt.id = order_items.option_id
                                    AND s.order_id = order_items.order_id AND s.shipped_at IS NOT NULL
                              )
                            RETURNING id, option_id
                        ), recorded AS (
                            INSERT INTO order_cancellation_items
                                (cancellation_id, order_item_id, quantity)
                            SELECT :cancellationId, id, :quantity FROM canceled
                        )
                        SELECT option_id FROM canceled
                        """)
                .param("cancellationId", cancellationId)
                .param("orderId", orderId)
                .param("itemId", item.orderItemId())
                .param("quantity", item.quantity())
                .query(Long.class)
                .optional();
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
                        FROM product_options o JOIN published_products p ON p.id = o.product_id
                        JOIN broadcast_products bp ON bp.product_id = o.product_id
                        JOIN broadcasts b ON b.id = bp.broadcast_id
                        WHERE o.id IN (:optionIds)
                          -- 시험 방송의 재고는 시험하는 사람이 바꾼 것이라 진짜 재고로 덮지 않는다.
                          AND NOT b.trial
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
