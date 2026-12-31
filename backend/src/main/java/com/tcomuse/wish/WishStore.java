package com.tcomuse.wish;

import com.tcomuse.wish.WishListResponse.Item;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class WishStore {

    private final JdbcClient jdbc;

    WishStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<Long> findProductIds(long memberId) {
        return jdbc.sql(
                        """
                        SELECT product_id
                        FROM product_wishes
                        WHERE member_id = :memberId
                        ORDER BY wished_at DESC, product_id DESC
                        """)
                .param("memberId", memberId)
                .query(Long.class)
                .list();
    }

    List<Item> findAll(long memberId) {
        return jdbc.sql(
                        """
                        SELECT w.product_id,
                               p.name,
                               p.image_url,
                               c.nickname AS company_nickname,
                               p.price AS current_price,
                               w.wished_price,
                               GREATEST(w.wished_price - p.price, 0) AS price_drop,
                               NOT EXISTS (
                                   SELECT 1 FROM product_options o
                                   WHERE o.product_id = p.id AND o.stock > 0
                               ) AS sold_out,
                               w.wished_at
                        FROM product_wishes w
                        JOIN products p ON p.id = w.product_id
                        JOIN members c ON c.id = p.company_id
                        WHERE w.member_id = :memberId
                        ORDER BY w.wished_at DESC, w.product_id DESC
                        """)
                .param("memberId", memberId)
                .query((row, number) ->
                        new Item(
                                row.getLong("product_id"),
                                row.getString("name"),
                                row.getString("image_url"),
                                row.getString("company_nickname"),
                                row.getInt("current_price"),
                                row.getInt("wished_price"),
                                row.getInt("price_drop"),
                                row.getBoolean("sold_out"),
                                row.getTimestamp("wished_at").toInstant()))
                .list();
    }

    Optional<Integer> findProductPrice(long productId) {
        return jdbc.sql("SELECT price FROM products WHERE id = :productId")
                .param("productId", productId)
                .query(Integer.class)
                .optional();
    }

    /** 같은 회원이 여러 기기나 탭에서 동시에 찜해도 500개 상한을 넘지 않게 회원 행을 잠근다. 키를 바꾸지 않아 FK INSERT는 막지 않는다. */
    void lockMember(long memberId) {
        jdbc.sql("SELECT id FROM members WHERE id = :memberId FOR NO KEY UPDATE")
                .param("memberId", memberId)
                .query(Long.class)
                .single();
    }

    boolean exists(long memberId, long productId) {
        return jdbc.sql(
                        """
                        SELECT EXISTS (
                            SELECT 1 FROM product_wishes
                            WHERE member_id = :memberId AND product_id = :productId
                        )
                        """)
                .param("memberId", memberId)
                .param("productId", productId)
                .query(Boolean.class)
                .single();
    }

    int countByMember(long memberId) {
        return jdbc.sql("SELECT count(*) FROM product_wishes WHERE member_id = :memberId")
                .param("memberId", memberId)
                .query(Integer.class)
                .single();
    }

    /** 이미 찜한 상품이면 처음 찜한 때의 가격과 시각을 그대로 둔다. */
    void insert(long memberId, long productId, int wishedPrice, Instant wishedAt) {
        jdbc.sql(
                        """
                        INSERT INTO product_wishes (member_id, product_id, wished_price, wished_at)
                        VALUES (:memberId, :productId, :wishedPrice, :wishedAt)
                        ON CONFLICT (member_id, product_id) DO NOTHING
                        """)
                .param("memberId", memberId)
                .param("productId", productId)
                .param("wishedPrice", wishedPrice)
                .param("wishedAt", Timestamp.from(wishedAt))
                .update();
    }

    void delete(long memberId, long productId) {
        jdbc.sql(
                        """
                        DELETE FROM product_wishes
                        WHERE member_id = :memberId AND product_id = :productId
                        """)
                .param("memberId", memberId)
                .param("productId", productId)
                .update();
    }
}
