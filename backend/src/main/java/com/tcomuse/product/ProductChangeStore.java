package com.tcomuse.product;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tcomuse.broadcast.Broadcast;
import com.tcomuse.product.MyProductDetailResponse.Option;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 올린 상품의 가격과 재고를 읽고 바꾸고, 바꾼 것을 남긴다. */
@Repository
class ProductChangeStore {

    private final JdbcClient jdbc;
    private final ObjectMapper json;

    ProductChangeStore(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** 바뀐 것만 담는다. 가격이 그대로면 {@code price}가 비어 있다. */
    @JsonInclude(Include.NON_EMPTY)
    record Values(Integer price, Map<Long, Integer> stocks) {}

    private record ProductRow(long id, String name, int price) {}

    private record OptionStock(long id, int stock) {}

    Optional<MyProductDetailResponse> find(long companyId, long productId, Instant now) {
        return jdbc.sql(
                        """
                        SELECT id, name, price FROM published_products
                        WHERE id = :product AND company_id = :company
                        """)
                .param("product", productId)
                .param("company", companyId)
                .query(ProductRow.class)
                .optional()
                .map(row ->
                        new MyProductDetailResponse(
                                row.id(),
                                row.name(),
                                row.price(),
                                !findSellingBroadcasts(productId, now).isEmpty(),
                                findOptions(productId)));
    }

    private List<Option> findOptions(long productId) {
        return jdbc.sql(
                        """
                        SELECT id, color, size, stock FROM product_options
                        WHERE product_id = :product ORDER BY id
                        """)
                .param("product", productId)
                .query(Option.class)
                .list();
    }

    /**
     * 이 상품을 바꾸는 다음 요청과 이 상품으로 만드는 새 방송은 트랜잭션이 끝날 때까지 기다린다. {@code FOR UPDATE}로 잠그면 이 상품을 모집 글에 담거나
     * 방송에서 소개하는 사람까지 기다린다.
     *
     * @return 지금 가격. 이 기업의 상품이 아니면 비어 있다
     */
    Optional<Integer> lockPrice(long companyId, long productId) {
        return jdbc.sql(
                        """
                        SELECT price FROM published_products
                        WHERE id = :product AND company_id = :company
                        FOR NO KEY UPDATE
                        """)
                .param("product", productId)
                .param("company", companyId)
                .query(Integer.class)
                .optional();
    }

    /** 이 번호로 이미 바꿨으면, 그때와 같은 것을 바꾸려 했는지. */
    Optional<Boolean> findSame(long productId, UUID requestId, ProductChangeRequest asked) {
        return jdbc.sql(
                        """
                        SELECT asked = :asked::jsonb FROM product_changes
                        WHERE product_id = :product AND request_id = :request
                        """)
                .param("asked", write(asked))
                .param("product", productId)
                .param("request", requestId)
                .query(Boolean.class)
                .optional();
    }

    /** 이 상품을 팔고 있는 방송. 끝난 뒤에도 잠시 그 방송에서 살 수 있어, 그동안도 팔고 있는 것으로 본다. */
    List<Long> findSellingBroadcasts(long productId, Instant now) {
        return jdbc.sql(
                        """
                        SELECT b.id FROM broadcast_products bp
                        JOIN broadcasts b ON b.id = bp.broadcast_id
                        WHERE bp.product_id = :product AND NOT b.trial
                          AND (b.status = 'LIVE' OR b.ended_at >= :orderableSince)
                        ORDER BY b.id
                        """)
                .param("product", productId)
                .param("orderableSince", Timestamp.from(now.minus(Broadcast.ORDERS_AFTER_END)))
                .query(Long.class)
                .list();
    }

    /**
     * 이 상품을 담은 방송이 켜지는 중이면 다 켜질 때까지 기다리고, 우리가 먼저면 그 방송은 가격이 저장된 뒤에 켜진다. 켜진 방송에서 가격이 바뀌는 일이 없게 한다.
     */
    void waitForStartingBroadcasts(long productId) {
        jdbc.sql(
                        """
                        SELECT b.id FROM broadcasts b
                        JOIN broadcast_products bp ON bp.broadcast_id = b.id
                        WHERE bp.product_id = :product AND b.status = 'SCHEDULED' AND NOT b.trial
                        ORDER BY b.id
                        FOR SHARE OF b
                        """)
                .param("product", productId)
                .query(Long.class)
                .list();
    }

    void updatePrice(long productId, int price) {
        jdbc.sql("UPDATE products SET price = :price WHERE id = :product")
                .param("price", price)
                .param("product", productId)
                .update();
    }

    /**
     * 지금 재고를 읽고, 바꿀 때까지 아무도 사거나 바꾸지 못하게 잠근다. 주문도 번호 순서로 줄이므로 서로 기다리다 멈추지 않는다.
     *
     * @return 옵션 번호와 재고. 이 상품의 옵션이 아닌 것은 빠진다
     */
    Map<Long, Integer> lockStocks(long productId, Collection<Long> optionIds) {
        Map<Long, Integer> stocks = new TreeMap<>();
        jdbc.sql(
                        """
                        SELECT id, stock FROM product_options
                        WHERE product_id = :product AND id = ANY(:options)
                        ORDER BY id
                        FOR NO KEY UPDATE
                        """)
                .param("product", productId)
                .param("options", optionIds.toArray(Long[]::new))
                .query(OptionStock.class)
                .list()
                .forEach(option -> stocks.put(option.id(), option.stock()));
        return stocks;
    }

    void updateStocks(Map<Long, Integer> stocks) {
        jdbc.sql(
                        """
                        UPDATE product_options o SET stock = changed.stock
                        FROM unnest(:options::bigint[], :stocks::int[]) AS changed (id, stock)
                        WHERE o.id = changed.id
                        """)
                .param("options", stocks.keySet().toArray(Long[]::new))
                .param("stocks", stocks.values().toArray(Integer[]::new))
                .update();
    }

    void record(
            long productId,
            long changedBy,
            UUID requestId,
            ProductChangeRequest asked,
            Values before,
            Values after,
            Instant now) {
        jdbc.sql(
                        """
                        INSERT INTO product_changes
                            (product_id, changed_by, request_id, asked, before, after, changed_at)
                        VALUES
                            (:product, :changedBy, :request, :asked::jsonb, :before::jsonb,
                             :after::jsonb, :now)
                        """)
                .param("product", productId)
                .param("changedBy", changedBy)
                .param("request", requestId)
                .param("asked", write(asked))
                .param("before", write(before))
                .param("after", write(after))
                .param("now", Timestamp.from(now))
                .update();
    }

    private String write(Object value) {
        return json.valueToTree(value).toString();
    }
}
