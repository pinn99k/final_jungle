package com.tcomuse.cart;

import com.tcomuse.cart.CartResponse.CartBroadcast;
import com.tcomuse.cart.CartResponse.Item;
import com.tcomuse.product.ProductOption;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class CartStore {

    private record Row(
            long optionId,
            long productId,
            String name,
            String companyNickname,
            String optionName,
            String imageUrl,
            int price,
            int stock,
            int quantity,
            Long broadcastId,
            String broadcastTitle,
            boolean onAir,
            String hostNickname) {}

    private final JdbcClient jdbc;

    CartStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * 담은 때가 아니라 번호로 줄을 세운다. 뺐다가 되돌려도 같은 자리에 온다.
     *
     * @param endedSince 이때보다 먼저 끝난 방송은 붙이지 않는다
     */
    List<Item> find(long buyerId, Instant endedSince) {
        return jdbc
                .sql(
                        """
                        SELECT c.option_id, p.id AS product_id, p.name, company.nickname AS company_nickname,
                               %s AS option_name,
                               p.image_url, p.price, o.stock, c.quantity, b.id AS broadcast_id, b.title AS broadcast_title,
                               COALESCE(b.status = 'LIVE', false) AS on_air, host.nickname AS host_nickname
                        FROM cart_items c
                        JOIN product_options o ON o.id = c.option_id
                        JOIN published_products p ON p.id = o.product_id
                        JOIN members company ON company.id = p.company_id
                        LEFT JOIN broadcasts b ON b.id = c.broadcast_id AND NOT b.trial
                            AND (b.status = 'LIVE' OR b.ended_at >= :endedSince)
                        -- 기업이 직접 진행한 방송은 진행자를 따로 주지 않는다. 이름이 아니라 번호로 가린다.
                        LEFT JOIN members host ON host.id = b.host_id AND b.host_id <> b.company_id
                        WHERE c.buyer_id = :buyerId
                        ORDER BY b.id DESC NULLS LAST, c.option_id DESC
                        """
                                .formatted(ProductOption.NAME))
                .param("buyerId", buyerId)
                .param("endedSince", Timestamp.from(endedSince))
                .query(Row.class)
                .list()
                .stream()
                .map(row ->
                        new Item(
                                row.optionId(),
                                row.productId(),
                                row.name(),
                                row.companyNickname(),
                                row.optionName(),
                                row.imageUrl(),
                                row.price(),
                                row.stock(),
                                row.quantity(),
                                row.broadcastId() == null
                                        ? null
                                        : new CartBroadcast(
                                                row.broadcastId(),
                                                row.broadcastTitle(),
                                                row.onAir(),
                                                row.hostNickname())))
                .toList();
    }

    /**
     * 이미 담은 것이면 수량을 그대로 둔다. 없는 옵션이면 거짓.
     *
     * <p>그 방송에 나오지 않는 상품이면 방송 없이 담는다. 다른 방송의 리포트에 섞이지 않는다.
     */
    boolean add(long buyerId, long optionId, Long broadcastId, int quantity) {
        return jdbc.sql(
                                """
                                INSERT INTO cart_items (buyer_id, option_id, broadcast_id, quantity)
                                SELECT :buyerId, o.id, bp.broadcast_id, :quantity
                                FROM product_options o JOIN published_products p ON p.id = o.product_id
                                LEFT JOIN broadcast_products bp
                                    ON bp.product_id = o.product_id AND bp.broadcast_id = :broadcastId
                                WHERE o.id = :optionId
                                ON CONFLICT (buyer_id, option_id) DO UPDATE
                                SET broadcast_id = COALESCE(EXCLUDED.broadcast_id, cart_items.broadcast_id)
                                """)
                        .param("buyerId", buyerId)
                        .param("optionId", optionId)
                        .param("broadcastId", broadcastId, Types.BIGINT)
                        .param("quantity", quantity)
                        .update()
                == 1;
    }

    boolean contains(long buyerId, long optionId) {
        return jdbc.sql(
                        """
                        SELECT EXISTS (
                            SELECT 1 FROM cart_items
                            WHERE buyer_id = :buyerId AND option_id = :optionId)
                        """)
                .param("buyerId", buyerId)
                .param("optionId", optionId)
                .query(Boolean.class)
                .single();
    }

    /** 담겨 있지 않으면 거짓. */
    boolean change(long buyerId, long optionId, int quantity) {
        return jdbc.sql(
                                """
                                UPDATE cart_items SET quantity = :quantity
                                WHERE buyer_id = :buyerId AND option_id = :optionId
                                  AND EXISTS (SELECT 1 FROM product_options o JOIN published_products p ON p.id = o.product_id
                                              WHERE o.id = :optionId)
                                """)
                        .param("buyerId", buyerId)
                        .param("optionId", optionId)
                        .param("quantity", quantity)
                        .update()
                == 1;
    }

    void remove(long buyerId, long optionId) {
        jdbc.sql("DELETE FROM cart_items WHERE buyer_id = :buyerId AND option_id = :optionId")
                .param("buyerId", buyerId)
                .param("optionId", optionId)
                .update();
    }

    /** 산 뒤에 다시 담은 것이 있으면 손님이 나중에 고른 그대로 둔다. */
    void putBack(long buyerId, long optionId, Long broadcastId, int quantity) {
        jdbc.sql(
                        """
                        INSERT INTO cart_items (buyer_id, option_id, broadcast_id, quantity)
                        VALUES (:buyerId, :optionId, :broadcastId, :quantity)
                        ON CONFLICT (buyer_id, option_id) DO NOTHING
                        """)
                .param("buyerId", buyerId)
                .param("optionId", optionId)
                .param("broadcastId", broadcastId, Types.BIGINT)
                .param("quantity", quantity)
                .update();
    }

    /** 이 수량만큼 담겨 있을 때만 뺀다. 빼지 못했으면 거짓. */
    boolean take(long buyerId, long optionId, int quantity) {
        return jdbc.sql(
                                """
                                DELETE FROM cart_items
                                WHERE buyer_id = :buyerId AND option_id = :optionId
                                  AND quantity = :quantity
                                """)
                        .param("buyerId", buyerId)
                        .param("optionId", optionId)
                        .param("quantity", quantity)
                        .update()
                == 1;
    }
}
