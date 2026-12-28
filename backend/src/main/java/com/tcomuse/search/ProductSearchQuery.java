package com.tcomuse.search;

import com.tcomuse.search.Understood.Front;
import com.tcomuse.search.Understood.TagWords;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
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
     * @param front 앞말("노트북 가방"의 "노트북")이 이름이나 태그에 있는지. 앞말이 없으면 늘 참이다
     * @param broadcastId 이 상품을 파는 방송 중인 방송. 없으면 {@code null}이다
     */
    record Hit(
            long id,
            String name,
            String imageUrl,
            int price,
            List<String> colors,
            List<String> tags,
            List<String> nameWords,
            String kind,
            boolean soldOut,
            boolean narrow,
            boolean front,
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
                        SELECT %s, %s AS narrow, %s AS front, found.broadcast_id
                        FROM found JOIN products p ON p.id = found.id
                        LEFT JOIN product_kinds k ON k.id = p.kind_id
                        ORDER BY found.place
                        """
                                .formatted(
                                        conditions.order,
                                        conditions.where,
                                        MAX_PRODUCTS,
                                        PRODUCT,
                                        conditions.narrow,
                                        conditions.front))
                .params(conditions.params)
                .query((row, number) -> hit(row))
                .list();
    }

    /**
     * 크게 틀 방송 하나. 원하는 것이 똑같이 맞으면 최근 5분에 채팅이 많은 방송이다.
     *
     * <p>품절된 상품으로는 부르지 않는다. "두꺼운 이불"에 얇은 이불 방송을 틀지 않게, 태그를 말했으면 하나는 맞아야 한다. 앞말("노트북 가방"의 "노트북")도
     * 맞아야 한다. 종류의 일부("딸기")를 찾으면 그것이 맞아야 한다.
     */
    Optional<LiveHit> findLive(Understood wanted) {
        Conditions conditions = new Conditions(wanted);
        // 방송 중인 상품부터 모으지 않으면, 맞는 것이 드물 때 DB가 상품 50만 개를 처음부터 훑는다.
        return jdbc.sql(
                        """
                        WITH on_air AS MATERIALIZED (
                            SELECT b.*, bp.product_id, bp.position
                            FROM broadcasts b JOIN broadcast_products bp ON bp.broadcast_id = b.id
                            WHERE b.status = 'LIVE')
                        SELECT %s, %s AS narrow, %s AS front, b.id AS broadcast_id, b.title, host.nickname, v.playback_url
                        FROM on_air b
                        JOIN members host ON host.id = b.host_id
                        JOIN products p ON p.id = b.product_id
                        LEFT JOIN product_kinds k ON k.id = p.kind_id
                        LEFT JOIN broadcast_videos v ON v.broadcast_id = b.id
                        WHERE %s AND %s AND %s AND %s
                          AND EXISTS (SELECT 1 FROM product_options o
                                      WHERE o.product_id = p.id AND o.stock > 0)
                        ORDER BY %s
                            (SELECT count(*) FROM chat_messages c
                             WHERE c.broadcast_id = b.id
                               AND c.sent_at > now() - INTERVAL '5 minutes') DESC,
                            b.started_at DESC, b.id DESC, b.position
                        LIMIT 1
                        """
                                .formatted(
                                        PRODUCT,
                                        conditions.narrow,
                                        conditions.front,
                                        conditions.where,
                                        conditions.anyTag,
                                        conditions.narrow,
                                        conditions.front,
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
            p.id, p.name, p.image_url, p.price, p.colors, p.tags, p.name_words, k.name AS kind,
            NOT EXISTS (SELECT 1 FROM product_options o
                        WHERE o.product_id = p.id AND o.stock > 0) AS sold_out\
            """;

    private static Hit hit(java.sql.ResultSet row) throws java.sql.SQLException {
        return new Hit(
                row.getLong("id"),
                row.getString("name"),
                row.getString("image_url"),
                row.getInt("price"),
                List.of((String[]) row.getArray("colors").getArray()),
                List.of((String[]) row.getArray("tags").getArray()),
                List.of((String[]) row.getArray("name_words").getArray()),
                row.getString("kind"),
                row.getBoolean("sold_out"),
                row.getBoolean("narrow"),
                row.getBoolean("front"),
                row.getObject("broadcast_id", Long.class));
    }

    /** 손님의 말은 모두 값으로 넘긴다. SQL에 이어 붙이는 것은 여기서 정한 글자뿐이다. */
    private static class Conditions {

        final Map<String, Object> params = new HashMap<>();
        final String where;
        final String anyTag;
        final String narrow;
        final String front;
        final String order;

        Conditions(Understood wanted) {
            List<String> filters = new ArrayList<>();
            if (!wanted.kinds().isEmpty()) {
                filters.add(kinds(wanted.kindWords()));
                params.put("kinds", wanted.kinds());
            }
            anyTag = wanted.tags().isEmpty() ? "TRUE" : tagged("tags", wanted.tags(), wanted);
            if (wanted.kinds().isEmpty()) {
                filters.add(anyTag);
            }
            if (!wanted.colors().isEmpty()) {
                filters.add("p.colors && ARRAY[:colors]::text[]");
                params.put("colors", wanted.colors());
            }
            if (!wanted.not().colors().isEmpty()) {
                // 다른 색으로도 팔면 남긴다.
                filters.add("(p.colors = '{}' OR NOT p.colors <@ ARRAY[:notColors]::text[])");
                params.put("notColors", wanted.not().colors());
            }
            if (!wanted.not().tags().isEmpty()) {
                filters.add("NOT " + tagged("notTags", wanted.not().tags(), wanted));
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
                matched.add(tagged("tag" + i, List.of(wanted.tags().get(i)), wanted));
            }
            narrow = narrow("narrow", wanted.narrow());
            List<String> fronts = new ArrayList<>();
            for (int i = 0; i < wanted.fronts().size(); i++) {
                fronts.add(front(i, wanted.fronts().get(i)));
            }
            front = fronts.isEmpty() ? "TRUE" : "(" + String.join(" AND ", fronts) + ")";
            String likely = wanted.narrow().isEmpty() ? "" : narrow + " DESC, ";
            if (!fronts.isEmpty()) {
                // "노트북 태블릿 파우치"에 둘 다 맞는 것이 없으면 하나라도 맞는 것이 앞에 온다.
                likely += "(" + String.join("::int + ", fronts) + "::int) DESC, ";
            }
            if (!wanted.likelyKinds().isEmpty()) {
                // 종류를 고르지 않은 상품은 NULL이 되는데, PostgreSQL은 큰 것부터 줄 세울 때 NULL을 맨 앞에 둔다.
                likely += "(p.kind_id IN (:likely)) IS TRUE DESC, ";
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

        /** 태그를 하나라도 달았거나, 이름에 그 태그를 뜻하는 말이 낱말로 있다. */
        private String tagged(String name, List<String> tags, Understood wanted) {
            Set<String> onTag = new LinkedHashSet<>();
            Set<String> inName = new LinkedHashSet<>();
            for (String tag : tags) {
                TagWords words = wanted.wordsOf(tag);
                onTag.addAll(words.onTag());
                inName.addAll(words.inName());
            }
            params.put(name, onTag);
            if (inName.isEmpty()) {
                return "p.tags && ARRAY[:%s]::text[]".formatted(name);
            }
            params.put(name + "Words", inName);
            return "(p.tags && ARRAY[:%1$s]::text[] OR p.name_words && ARRAY[:%1$sWords]::text[])"
                    .formatted(name);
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

        /**
         * 앞말마다 뜻이 같은 말 하나는 이름이나 태그에 있어야 한다. 태그는 "노트북수납"처럼 다른 말과 붙어 있어도 된다.
         *
         * <p>붙여 쓴 글자로 먼저 고르고, 든 상품만 두 가지를 다시 본다. "티셔츠"의 "셔츠"는 지우고도 남아야 하고, "미니 트위드"의 "니트"처럼 낱말 가운데서
         * 다음 낱말로 이어진 것은 세지 않는다.
         */
        private String front(int number, Front front) {
            String prefix = "front" + number + "_";
            // 이름과 태그를 따로 견주면 5만 개짜리 종류에서 두 배 가까이 걸린다.
            String joined =
                    "lower(replace(p.name, ' ', '') || ' ' || array_to_string(p.tags, ' '))";
            String left = joined;
            for (int i = 0; i < front.longer().size(); i++) {
                String param = prefix + "longer" + i;
                left = "replace(%s, :%s, ' ')".formatted(left, param);
                params.put(param, front.longer().get(i));
            }
            List<String> any = new ArrayList<>();
            List<String> inJoined = new ArrayList<>();
            List<String> inLeft = new ArrayList<>();
            List<String> patterns = new ArrayList<>();
            for (int i = 0; i < front.same().size(); i++) {
                String word = front.same().get(i);
                String param = prefix + i;
                params.put(param, word);
                if (word.length() == 1) {
                    any.add("(p.name_words || p.tags) @> ARRAY[:%s]::text[]".formatted(param));
                } else {
                    inJoined.add("strpos(%s, :%s) > 0".formatted(joined, param));
                    inLeft.add("strpos(rest.text, :%s) > 0".formatted(param));
                    patterns.add(pattern(word));
                }
            }
            if (!inJoined.isEmpty()) {
                params.put(prefix + "pattern", String.join("|", patterns));
                any.add(
                        """
                        CASE WHEN %s THEN
                            lower(p.name || ' ' || array_to_string(p.tags, ' ')) ~ :%spattern
                            AND (SELECT %s FROM (SELECT %s AS text) AS rest)
                        ELSE FALSE END\
                        """
                                .formatted(
                                        String.join(" OR ", inJoined),
                                        prefix,
                                        String.join(" OR ", inLeft),
                                        left));
            }
            return "(" + String.join(" OR ", any) + ")";
        }

        /** 띄어 쓴 이름에서 그 말을 찾는 정규식. 사전의 말은 글자와 숫자, 점으로만 되어 있다. */
        private static String pattern(String word) {
            String plain = word.replace(".", "\\.");
            if (word.matches("[a-z0-9.]+")) {
                // "3pcs"는 pc가 아니다.
                return "(?<![a-z0-9])" + plain + "(?![a-z0-9])";
            }
            String spaced =
                    word.chars()
                            .mapToObj(letter -> letter == '.' ? "\\." : Character.toString(letter))
                            .collect(Collectors.joining("\\s*"));
            // "설탕 쿠키"에 '무설탕' 쿠키는 맞지 않고, "식탁 의자"에 '나무식탁의자'는 맞다.
            return "(?<!(^|[^가-힣])무)" + plain + "|(?<!\\S)" + spaced;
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
