package com.tcomuse.search;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 알아들은 것으로 상품과 방송을 찾는다. */
@Repository
class ProductSearchQuery {

    static final int MAX_PRODUCTS = 20;

    private final JdbcClient jdbc;

    ProductSearchQuery(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * 찾은 상품.
     *
     * @param narrow 종류의 일부("딸기")를 찾았을 때 그것이 맞는지. 종류만 찾았으면 늘 참이다
     * @param broadcastId 이 상품을 파는 방송 중인 방송. 없으면 {@code null}이다
     */
    record Hit(
            long id,
            String name,
            String imageUrl,
            int price,
            String color,
            List<String> tags,
            String kind,
            boolean soldOut,
            boolean narrow,
            Long broadcastId) {}

    record LiveHit(Hit product, String title, String hostNickname, String playbackUrl) {}

    /** 원하는 것이 많이 맞는 상품이 앞에 오고, 같으면 방송 중인 상품이 앞에 온다. */
    List<Hit> findProducts(Understood wanted) {
        Conditions conditions = new Conditions(wanted);
        return jdbc.sql(
                        """
                        WITH live AS (
                            SELECT DISTINCT ON (bp.product_id) bp.product_id, b.id AS broadcast_id
                            FROM broadcasts b JOIN broadcast_products bp ON bp.broadcast_id = b.id
                            WHERE b.status = 'LIVE'
                            ORDER BY bp.product_id, b.started_at DESC, b.id DESC),
                        found AS (
                            SELECT p.id, live.broadcast_id,
                                   row_number() OVER (ORDER BY %s (live.broadcast_id IS NOT NULL) DESC, p.id DESC) AS place
                            FROM products p LEFT JOIN live ON live.product_id = p.id
                            WHERE %s
                            ORDER BY place LIMIT %d)
                        SELECT %s, %s AS narrow, found.broadcast_id
                        FROM found JOIN products p ON p.id = found.id
                        LEFT JOIN product_kinds k ON k.id = p.kind_id
                        ORDER BY found.place
                        """
                                .formatted(
                                        conditions.order,
                                        conditions.where,
                                        MAX_PRODUCTS,
                                        PRODUCT,
                                        conditions.narrow))
                .params(conditions.params)
                .query((row, number) -> hit(row))
                .list();
    }

    /**
     * 크게 틀 방송 하나. 원하는 것이 똑같이 맞으면 최근 5분에 채팅이 많은 방송이다.
     *
     * <p>품절된 상품으로는 부르지 않는다. "두꺼운 이불"에 얇은 이불 방송을 틀지 않게, 태그를 말했으면 하나는 맞아야 한다. 종류의 일부("딸기")를 찾으면 그것이
     * 맞아야 한다.
     */
    Optional<LiveHit> findLive(Understood wanted) {
        Conditions conditions = new Conditions(wanted);
        return jdbc.sql(
                        """
                        SELECT %s, %s AS narrow, b.id AS broadcast_id, b.title, host.nickname, v.playback_url
                        FROM broadcasts b
                        JOIN members host ON host.id = b.host_id
                        JOIN broadcast_products bp ON bp.broadcast_id = b.id
                        JOIN products p ON p.id = bp.product_id
                        LEFT JOIN product_kinds k ON k.id = p.kind_id
                        LEFT JOIN broadcast_videos v ON v.broadcast_id = b.id
                        WHERE b.status = 'LIVE' AND %s AND %s AND %s
                          AND EXISTS (SELECT 1 FROM product_options o
                                      WHERE o.product_id = p.id AND o.stock > 0)
                        ORDER BY %s
                            (SELECT count(*) FROM chat_messages c
                             WHERE c.broadcast_id = b.id
                               AND c.sent_at > now() - INTERVAL '5 minutes') DESC,
                            b.started_at DESC, b.id DESC, bp.position
                        LIMIT 1
                        """
                                .formatted(
                                        PRODUCT,
                                        conditions.narrow,
                                        conditions.where,
                                        conditions.anyTag,
                                        conditions.narrow,
                                        conditions.order))
                .params(conditions.params)
                .query((row, number) ->
                        new LiveHit(
                                hit(row),
                                row.getString("title"),
                                row.getString("nickname"),
                                row.getString("playback_url")))
                .optional();
    }

    private static final String PRODUCT =
            """
            p.id, p.name, p.image_url, p.price, p.color, p.tags, k.name AS kind,
            NOT EXISTS (SELECT 1 FROM product_options o
                        WHERE o.product_id = p.id AND o.stock > 0) AS sold_out\
            """;

    private static Hit hit(java.sql.ResultSet row) throws java.sql.SQLException {
        return new Hit(
                row.getLong("id"),
                row.getString("name"),
                row.getString("image_url"),
                row.getInt("price"),
                row.getString("color"),
                List.of((String[]) row.getArray("tags").getArray()),
                row.getString("kind"),
                row.getBoolean("sold_out"),
                row.getBoolean("narrow"),
                row.getObject("broadcast_id", Long.class));
    }

    /** 손님의 말은 모두 값으로 넘긴다. SQL에 이어 붙이는 것은 여기서 정한 글자뿐이다. */
    private static class Conditions {

        final Map<String, Object> params = new HashMap<>();
        final String where;
        final String anyTag;
        final String narrow;
        final String order;

        Conditions(Understood wanted) {
            List<String> filters = new ArrayList<>();
            if (!wanted.kinds().isEmpty()) {
                filters.add(kinds(wanted.kindWords()));
                params.put("kinds", wanted.kinds());
            }
            anyTag = wanted.tags().isEmpty() ? "TRUE" : "p.tags && ARRAY[:tags]::text[]";
            if (!wanted.tags().isEmpty()) {
                params.put("tags", wanted.tags());
            }
            if (wanted.kinds().isEmpty()) {
                filters.add(anyTag);
            }
            if (!wanted.colors().isEmpty()) {
                filters.add("p.color IN (:colors)");
                params.put("colors", wanted.colors());
            }
            if (!wanted.not().colors().isEmpty()) {
                filters.add("(p.color IS NULL OR p.color NOT IN (:notColors))");
                params.put("notColors", wanted.not().colors());
            }
            if (!wanted.not().tags().isEmpty()) {
                filters.add("NOT p.tags && ARRAY[:notTags]::text[]");
                params.put("notTags", wanted.not().tags());
            }
            if (!wanted.not().kinds().isEmpty()) {
                filters.add("(p.kind_id IS NULL OR p.kind_id NOT IN (:notKinds))");
                params.put("notKinds", wanted.not().kinds());
            }
            if (!wanted.not().narrow().isEmpty()) {
                filters.add("NOT " + narrow("notNarrow", wanted.not().narrow()));
            }
            if (wanted.price().min() != null) {
                filters.add("p.price >= :minPrice");
                params.put("minPrice", wanted.price().min());
            }
            if (wanted.price().max() != null) {
                filters.add("p.price <= :maxPrice");
                params.put("maxPrice", wanted.price().max());
            }
            each("name", wanted.names()).forEach(filters::add);
            where = filters.isEmpty() ? "TRUE" : String.join(" AND ", filters);

            List<String> matched = new ArrayList<>(each("hint", wanted.hints()));
            for (int i = 0; i < wanted.tags().size(); i++) {
                matched.add("p.tags @> ARRAY[:tag" + i + "]::text[]");
                params.put("tag" + i, wanted.tags().get(i));
            }
            narrow = narrow("narrow", wanted.narrow());
            String likely = wanted.narrow().isEmpty() ? "" : narrow + " DESC, ";
            if (!wanted.likelyKinds().isEmpty()) {
                likely += "(p.kind_id IN (:likely)) DESC, ";
                params.put("likely", wanted.likelyKinds());
            }
            if (!wanted.kindWords().isEmpty()) {
                likely += "(p.kind_id IS NOT NULL) DESC, ";
            }
            order =
                    matched.isEmpty()
                            ? likely
                            : likely
                                    + matched.stream()
                                            .map(each -> "(" + each + ")::int")
                                            .reduce((a, b) -> a + " + " + b)
                                            .orElseThrow()
                                    + " DESC, ";
        }

        /** 기업이 종류를 고르지 않은 상품은 이름에 그 말이 있으면 맞다. "롱 패딩"은 이름에 붙여 썼을 수도 있다. */
        private String kinds(List<String> words) {
            if (words.isEmpty()) {
                return "p.kind_id IN (:kinds)";
            }
            params.put("kindWords", words);
            params.put("kindWord", String.join("", words));
            return """
            (p.kind_id IN (:kinds) OR (p.kind_id IS NULL AND (
                p.name_words @> ARRAY[:kindWords]::text[] OR p.name_words @> ARRAY[:kindWord]::text[])))
            """;
        }

        /** 이름은 띄어쓰기가 제각각이라 붙여서 견준다. "배"는 "배송"에도 있어 한 글자는 낱말이 같을 때만 맞다. */
        private String narrow(String name, List<String> words) {
            List<String> any = new ArrayList<>();
            for (int i = 0; i < words.size(); i++) {
                String param = name + i;
                any.add("p.tags @> ARRAY[:%s]::text[]".formatted(param));
                any.add(
                        (words.get(i).length() == 1
                                        ? "p.name_words @> ARRAY[:%s]::text[]"
                                        : "strpos(replace(lower(p.name), ' ', ''), :%s) > 0")
                                .formatted(param));
                params.put(param, words.get(i));
            }
            return any.isEmpty() ? "TRUE" : "(" + String.join(" OR ", any) + ")";
        }

        private List<String> each(String name, List<String> words) {
            List<String> filters = new ArrayList<>();
            for (int i = 0; i < words.size(); i++) {
                String param = name + i;
                filters.add(
                        "(p.name_words @> ARRAY[:%1$s]::text[] OR p.tags @> ARRAY[:%1$s]::text[])"
                                .formatted(param));
                params.put(param, words.get(i));
            }
            return filters;
        }
    }
}
