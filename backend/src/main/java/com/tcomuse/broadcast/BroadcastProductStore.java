package com.tcomuse.broadcast;

import com.tcomuse.broadcast.BroadcastProduct.Option;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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
            String sizeGuide,
            boolean introduced) {}

    private final JdbcClient jdbc;

    BroadcastProductStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 라이브 목록과 같은 대표 사진을 고른다. 상품 옵션과 재고는 미리보기에서 쓰지 않는다. */
    Optional<String> shareImage(long broadcastId) {
        return jdbc.sql(
                        """
                        SELECT p.image_url
                        FROM broadcast_products bp
                        JOIN products p ON p.id = bp.product_id
                        WHERE bp.broadcast_id = :broadcast
                        ORDER BY CASE WHEN p.id = (
                            SELECT product_id FROM broadcast_events
                            WHERE broadcast_id = :broadcast AND product_id IS NOT NULL
                            ORDER BY id DESC LIMIT 1
                        ) THEN 0 ELSE 1 END, bp.position
                        LIMIT 1
                        """)
                .param("broadcast", broadcastId)
                .query(String.class)
                .optional();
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
                        // 바로 stream()을 부르면 닫을 때까지 DB 연결을 돌려주지 않는다.
                        .list()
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
                        SELECT p.id, p.name, p.image_url, p.price, p.material, p.care, p.size_guide,
                               EXISTS (SELECT 1 FROM broadcast_events e
                                       WHERE e.broadcast_id = bp.broadcast_id
                                         AND e.product_id = p.id) AS introduced
                        FROM broadcast_products bp JOIN published_products p ON p.id = bp.product_id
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
                                row.introduced(),
                                options.getOrDefault(row.id(), List.of())))
                .toList();
    }

    boolean contains(long broadcastId, long productId) {
        return jdbc.sql(
                        """
                        SELECT EXISTS (SELECT 1 FROM broadcast_products JOIN published_products p ON p.id = product_id
                        WHERE broadcast_id = :broadcast AND product_id = :product)
                        """)
                .param("broadcast", broadcastId)
                .param("product", productId)
                .query(Boolean.class)
                .single();
    }

    /** 이 방송에 담은 상품의 번호. */
    Set<Long> findIds(long broadcastId) {
        return Set.copyOf(
                jdbc.sql(
                                "SELECT product_id FROM broadcast_products JOIN published_products p ON p.id = product_id WHERE broadcast_id = :broadcast")
                        .param("broadcast", broadcastId)
                        .query(Long.class)
                        .list());
    }

    /** 마지막으로 소개한 상품. 아직 소개한 상품이 없으면 비어 있다. */
    Optional<CurrentProduct> findCurrent(long broadcastId) {
        return jdbc.sql(
                        """
                        SELECT shown.product_id, COALESCE(cleared.id, shown.id) AS event_id,
                               shown.offset_ms, cleared.offset_ms AS ended_ms
                        FROM (SELECT id, broadcast_id, product_id, offset_ms FROM broadcast_events
                              WHERE broadcast_id = :broadcast AND product_id IS NOT NULL
                              ORDER BY id DESC LIMIT 1) shown
                        JOIN published_products p ON p.id = shown.product_id
                        LEFT JOIN broadcast_events cleared
                               ON cleared.broadcast_id = shown.broadcast_id
                              AND cleared.type = 'PRODUCT_CHANGED'
                              AND cleared.product_id IS NULL
                              AND cleared.id > shown.id
                        ORDER BY cleared.id LIMIT 1
                        """)
                .param("broadcast", broadcastId)
                .query(CurrentProduct.class)
                .optional();
    }

    /** 설명 끝내기 역시 다음 장면의 경계다. 경계를 계산한 다음 상품이 없는 줄을 뺀다. */
    List<CurrentProduct> introductions(long broadcastId) {
        return jdbc.sql(
                        """
                        SELECT product_id, event_id, offset_ms, ended_ms
                        FROM (SELECT product_id, id AS event_id, offset_ms,
                                     lead(offset_ms) OVER (ORDER BY id) AS ended_ms
                              FROM broadcast_events
                              WHERE broadcast_id = :broadcast AND type = 'PRODUCT_CHANGED') shown
                        JOIN published_products p ON p.id = shown.product_id
                        WHERE ended_ms IS NULL OR ended_ms > offset_ms
                        ORDER BY event_id
                        """)
                .param("broadcast", broadcastId)
                .query(CurrentProduct.class)
                .list();
    }

    /** 상품 하나를 소개한 동안. 아직 소개하는 중이면 {@code endedAt}이 {@code null}이다. */
    record Introduced(Instant startedAt, long offsetMs, Instant endedAt) {}

    /** 여러 번 소개했으면 가장 길게 소개한 때. 잘못 눌러 잠깐 넘어간 것을 장면으로 보여 주지 않는다. */
    Optional<Introduced> findIntroduced(long broadcastId, long productId, Instant now) {
        return jdbc.sql(
                        """
                        SELECT occurred_at AS started_at, offset_ms, next_at AS ended_at
                        FROM (SELECT product_id, occurred_at, offset_ms,
                                     lead(occurred_at) OVER (ORDER BY id) AS next_at
                              FROM broadcast_events
                              WHERE broadcast_id = :broadcast AND type = 'PRODUCT_CHANGED') shown
                        WHERE product_id = :product
                        ORDER BY COALESCE(next_at, :now) - occurred_at DESC, occurred_at
                        LIMIT 1
                        """)
                .param("broadcast", broadcastId)
                .param("product", productId)
                .param("now", Timestamp.from(now))
                .query((row, number) -> {
                    Timestamp endedAt = row.getTimestamp("ended_at");
                    return new Introduced(
                            row.getTimestamp("started_at").toInstant(),
                            row.getLong("offset_ms"),
                            endedAt == null ? null : endedAt.toInstant());
                })
                .optional();
    }

    record Participants(
            long companyId,
            String companyNickname,
            long hostId,
            String hostNickname,
            boolean hasVideo) {}

    Participants participants(long broadcastId) {
        return jdbc.sql(
                        """
                        SELECT b.company_id, c.nickname AS company_nickname, b.host_id, h.nickname AS host_nickname,
                          EXISTS (SELECT 1 FROM broadcast_videos v WHERE v.broadcast_id = b.id) AS has_video
                        FROM broadcasts b JOIN members c ON c.id = b.company_id JOIN members h ON h.id = b.host_id
                        WHERE b.id = :broadcast
                        """)
                .param("broadcast", broadcastId)
                .query(Participants.class)
                .single();
    }
}
