package com.tcomuse.broadcast;

import com.tcomuse.broadcast.BroadcastProduct.Option;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 방송에 담은 상품과 지금 소개하는 상품을 읽는다. 바꾼 기록은 {@link BroadcastEventStore}가 적는다. */
@Repository
class BroadcastProductStore {

    private record OptionRow(long productId, long id, String color, String size, int stock) {}

    private record ProductRow(
            long id,
            String name,
            String imageUrl,
            int price,
            String material,
            String care,
            String sizeGuide) {}

    private final JdbcClient jdbc;

    BroadcastProductStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 소개할 순서대로. */
    List<BroadcastProduct> findAll(long broadcastId) {
        Map<Long, List<Option>> options =
                jdbc
                        .sql(
                                """
                                SELECT o.product_id, o.id, o.color, o.size, o.stock
                                FROM product_options o
                                JOIN broadcast_products bp ON bp.product_id = o.product_id
                                WHERE bp.broadcast_id = :broadcast
                                ORDER BY o.id
                                """)
                        .param("broadcast", broadcastId)
                        .query(OptionRow.class)
                        .stream()
                        .collect(
                                Collectors.groupingBy(
                                        OptionRow::productId,
                                        Collectors.mapping(
                                                row ->
                                                        new Option(
                                                                row.id(),
                                                                row.color(),
                                                                row.size(),
                                                                row.stock()),
                                                Collectors.toList())));
        return jdbc
                .sql(
                        """
                        SELECT p.id, p.name, p.image_url, p.price, p.material, p.care, p.size_guide
                        FROM broadcast_products bp JOIN products p ON p.id = bp.product_id
                        WHERE bp.broadcast_id = :broadcast
                        ORDER BY bp.position
                        """)
                .param("broadcast", broadcastId)
                .query(ProductRow.class)
                .list()
                .stream()
                .map(row ->
                        new BroadcastProduct(
                                row.id(),
                                row.name(),
                                row.imageUrl(),
                                row.price(),
                                row.material(),
                                row.care(),
                                row.sizeGuide(),
                                options.getOrDefault(row.id(), List.of())))
                .toList();
    }

    boolean contains(long broadcastId, long productId) {
        return jdbc.sql(
                        """
                        SELECT EXISTS (SELECT 1 FROM broadcast_products
                        WHERE broadcast_id = :broadcast AND product_id = :product)
                        """)
                .param("broadcast", broadcastId)
                .param("product", productId)
                .query(Boolean.class)
                .single();
    }

    /** 아직 소개한 상품이 없으면 비어 있다. */
    Optional<CurrentProduct> findCurrent(long broadcastId) {
        return jdbc.sql(
                        """
                        SELECT product_id, id AS event_id, offset_ms FROM broadcast_events
                        WHERE broadcast_id = :broadcast AND type = 'PRODUCT_CHANGED'
                        ORDER BY id DESC LIMIT 1
                        """)
                .param("broadcast", broadcastId)
                .query(CurrentProduct.class)
                .optional();
    }

    /** 이 방송의 상품을 파는 기업의 이름. */
    String findCompanyNickname(long broadcastId) {
        return jdbc.sql(
                        """
                        SELECT m.nickname FROM broadcasts b JOIN members m ON m.id = b.company_id
                        WHERE b.id = :broadcast
                        """)
                .param("broadcast", broadcastId)
                .query(String.class)
                .single();
    }
}
