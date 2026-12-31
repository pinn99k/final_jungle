package com.tcomuse.search;

import com.tcomuse.product.ProductSort;
import com.tcomuse.search.Place.Step;
import com.tcomuse.search.Understood.ColorWords;
import com.tcomuse.search.Understood.Front;
import com.tcomuse.search.Understood.TagWords;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 알아들은 것으로 상품과 방송을 찾는다. */
@Repository
class ProductSearchQuery {

    /** 그 종류의 상품. 기업이 종류를 고르지 않은 상품은 이름에 그 말이 있으면 맞다. "롱 패딩"은 이름에 붙여 썼을 수도 있다. */
    static final String OF_KINDS =
            """
            (p.kind_id IN (:kinds) OR (p.kind_id IS NULL AND (
                p.name_words @> ARRAY[:kindWords]::text[] OR p.name_words @> ARRAY[:kindWord]::text[])))
            """;

    /** 상품 정보에 적은 무게와 부피. 색인 ix_products_weight, ix_products_volume과 식이 같아야 한다. */
    static final String WEIGHT = "(p.details->'weight'->>'g')::numeric";

    static final String VOLUME =
            "COALESCE(p.details->'capacity'->>'ml', p.details->'weight'->>'ml')::numeric";

    /** 한 번에 주는 상품 수. */
    static final int PAGE_SIZE = 20;

    private final JdbcClient jdbc;
    private final AnswerWords answers;

    ProductSearchQuery(JdbcClient jdbc, AnswerWords answers) {
        this.jdbc = jdbc;
        this.answers = answers;
    }

    /**
     * 찾은 상품.
     *
     * @param answered 찾는 태그 가운데 기업이 상품 정보에 그렇다고 답한 것
     * @param soldOut 손님이 색이나 크기를 말했으면 그 색과 크기가 품절인지
     * @param narrow 종류의 일부("딸기")를 찾았을 때 그것이 맞는지. 종류만 찾았으면 늘 참이다
     * @param front 앞말("노트북 가방"의 "노트북")이 이름이나 태그에 있는지. 앞말이 없으면 늘 참이다
     * @param measured 손님이 말한 가격, 크기, 무게 가운데 맞는 것의 이름
     * @param opposite 찾는 것과 반대인 말. "롱패딩"을 찾았는데 "숏패딩"인 상품이다. 반대가 아니면 {@code null}이다
     * @param broadcastId 이 상품을 파는 방송 중인 방송. 없으면 {@code null}이다
     */
    record Hit(
            long id,
            String name,
            String imageUrl,
            int price,
            List<String> colors,
            List<String> tags,
            Set<String> answered,
            List<String> nameWords,
            String kind,
            boolean soldOut,
            boolean narrow,
            boolean front,
            List<String> measured,
            String opposite,
            Long broadcastId) {}

    /**
     * @param next 이어서 찾을 자리. 더 없으면 {@code null}이다
     */
    record Page(List<Hit> products, Place next) {}

    record LiveHit(Hit product, String title, String hostNickname, String playbackUrl) {}

    private record Placed(Hit product, Place place) {}

    /**
     * 원하는 것이 모두 맞고 살 수 있는 상품, 나머지는 많이 맞는 것부터. 같으면 방송 중인 것, 최근에 올린 것이 앞에 온다. 손님이 순서를 골랐으면 맞는 것과 비슷한
     * 것을 나눈 뒤 그 순서로 놓는다.
     *
     * <p>앞 단계에서 한 묶음이 차면 멈춘다. 한 번에 줄을 세우면 스무 개를 주려고 그 종류의 상품 수만 개를 모두 꺼낸다(docs/adr.md #277).
     *
     * <p>보는 사이에 방송이 켜지거나 꺼지고 품절되면 상품의 자리가 바뀐다. 그 상품은 다음 묶음에 또 있거나 빠질 수 있다.
     *
     * @param wished {@code wanted}에서 푼 것까지 든 말. 푼 것은 맞는 상품을 앞에 놓는 데 쓴다. 푼 것이 없으면 {@code wanted}와 같다
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    Page findProducts(Understood wanted, Understood wished, Chosen chosen, Place after) {
        setPlanner();
        Conditions conditions = new Conditions(wanted, wished, chosen, answers);
        // 푼 것까지 모두 맞는 상품은 없어서 풀었다. 그런 상품을 찾는 앞의 두 단계는 건너뛴다.
        Step first = chosen.sort() == null && !conditions.isLoose ? Step.LIVE : Step.REST;
        List<Placed> found = new ArrayList<>();
        for (Step step : Step.values()) {
            if (step.compareTo(first) >= 0
                    && step.compareTo(after.step()) >= 0
                    && found.size() <= PAGE_SIZE) {
                Place from = step == after.step() ? after : after.startOf(step);
                found.addAll(find(wanted, conditions, chosen, from));
            }
        }
        // 딸기를 찾는데 딸기가 있으면 다른 과일은 빼고, 없으면 다른 과일을 비슷한 것으로 준다. 딸기가 늘 앞에 오니 맨 앞만 보면 있는지 안다.
        boolean onlyNarrow =
                after.onlyNarrow() || (!found.isEmpty() && found.getFirst().product().narrow());
        if (onlyNarrow) {
            found.removeIf(placed -> !placed.product().narrow());
        }
        List<Hit> page = found.stream().limit(PAGE_SIZE).map(Placed::product).toList();
        if (found.size() <= PAGE_SIZE) {
            return new Page(page, null);
        }
        Place next = found.get(PAGE_SIZE - 1).place();
        return new Page(page, onlyNarrow ? next.withOnlyNarrow() : next);
    }

    /**
     * 같은 모양의 SQL을 열 번쯤 받으면 DB는 찾는 말을 보지 않고 정한 순서를 다시 쓴다. 그러면 흔한 말인 "방수"를 드문 말처럼 읽어 1초가 넘게 걸린다. 이
     * 트랜잭션에서는 찾는 말을 볼 때마다 새로 정하게 한다.
     *
     * <p>JIT는 식을 기계어로 바꾸는 데만 0.5초가 들어 끈다. 상품이 많은 종류를 찾을 때마다 켜졌다.
     */
    private void setPlanner() {
        jdbc.sql(
                        """
                        SELECT set_config('plan_cache_mode', 'force_custom_plan', true),
                               set_config('jit', 'off', true)
                        """)
                .query()
                .singleRow();
    }

    private List<Placed> find(Understood wanted, Conditions conditions, Chosen chosen, Place from) {
        String found =
                switch (from.step()) {
                    case LIVE ->
                            """
                            SELECT p.id, 0 AS rank FROM live JOIN products p ON p.id = live.product_id
                            WHERE %s AND %s AND p.id < :fromId
                            ORDER BY p.id DESC LIMIT %d
                            """
                                    .formatted(
                                            conditions.perfect, conditions.inStock, PAGE_SIZE + 1);
                    case RECENT ->
                            """
                            SELECT p.id, 0 AS rank FROM products p
                            WHERE %s AND %s AND p.id < :fromId
                              AND NOT EXISTS (SELECT 1 FROM live WHERE live.product_id = p.id)
                            ORDER BY p.id DESC LIMIT %d
                            """
                                    .formatted(
                                            conditions.perfect, conditions.inStock, PAGE_SIZE + 1);
                    // 맞는 정도와 재고를 한 번만 셈하려고 안에서 모두 셈하고(OFFSET 0) 밖에서 고른다.
                    case REST ->
                            chosen.sort() != null
                                    ? sorted(conditions, chosen.sort())
                                    : """
                                    SELECT id, rank FROM (
                                        SELECT id, %s AS shown,
                                               match * 4 + in_stock::int * 2 + on_air::int AS rank
                                        FROM (SELECT p.id, %s AS match, %s AS in_stock,
                                                     live.product_id IS NOT NULL AS on_air
                                              FROM products p LEFT JOIN live ON live.product_id = p.id
                                              WHERE %s OFFSET 0) AS counted) AS ranked
                                    WHERE NOT shown AND (rank, id) < (:fromRank, :fromId)
                                    ORDER BY rank DESC, id DESC LIMIT %d
                                    """
                                            .formatted(
                                                    // 풀고 찾을 때는 앞 단계에서 준 것이 없다. "네이비 M"에 검정
                                                    // M과 네이비 L만 파는 상품도 다 맞아 보인다.
                                                    conditions.isLoose
                                                            ? "FALSE"
                                                            : "match = %d AND in_stock"
                                                                    .formatted(
                                                                            conditions
                                                                                    .perfectMatch),
                                                    conditions.match,
                                                    conditions.inStock,
                                                    conditions.where,
                                                    PAGE_SIZE + 1);
                };
        return jdbc.sql(
                        """
                        WITH live AS (
                            SELECT DISTINCT ON (bp.product_id) bp.product_id, b.id AS broadcast_id
                            FROM broadcasts b JOIN broadcast_products bp ON bp.broadcast_id = b.id
                            WHERE b.status = 'LIVE'
                            ORDER BY bp.product_id, b.started_at DESC, b.id DESC),
                        found AS MATERIALIZED (%s)
                        SELECT %s, live.broadcast_id, found.rank
                        FROM found JOIN products p ON p.id = found.id
                        LEFT JOIN live ON live.product_id = p.id
                        LEFT JOIN product_kinds k ON k.id = p.kind_id
                        ORDER BY found.rank DESC, found.id DESC
                        """
                                .formatted(found, conditions.product))
                .params(conditions.params)
                .param("fromRank", from.rank())
                .param("fromId", from.id())
                .query((row, number) -> {
                    Hit hit = hit(row, wanted);
                    return new Placed(hit, from.at(from.step(), row.getLong("rank"), hit.id()));
                })
                .list();
    }

    /**
     * 손님이 고른 순서로. 맞는 것, 그 종류이지만 다른 것이 어긋난 것, 나머지로 먼저 나누고 그 안에서 줄을 세운다. 비싼 순으로 본다고 다른 물건이 맨 앞에 오지 않게
     * 한다.
     *
     * <p>나눈 것과 가격(또는 산 사람 수)을 한 숫자에 담는다. 가격은 열 자리를 넘지 않는다.
     */
    private static String sorted(Conditions conditions, ProductSort sort) {
        String value =
                switch (sort) {
                    case NEWEST -> "0";
                    case TRENDING, POPULAR -> "COALESCE(sold.buyers, 0)";
                    case PRICE_LOW -> "%d - p.price".formatted(Integer.MAX_VALUE);
                    case PRICE_HIGH -> "p.price";
                };
        String buyers = sort.buyers();
        return """
        SELECT id, rank FROM (
            SELECT p.id, (%s)::int * 20000000000 + (%s)::int * 10000000000 + %s AS rank
            FROM products p %s
            WHERE %s OFFSET 0) AS ranked
        WHERE (rank, id) < (:fromRank, :fromId)
        ORDER BY rank DESC, id DESC LIMIT %d
        """
                .formatted(
                        conditions.fits,
                        conditions.narrow,
                        value,
                        buyers == null
                                ? ""
                                : "LEFT JOIN (%s) sold ON sold.product_id = p.id".formatted(buyers),
                        conditions.where,
                        PAGE_SIZE + 1);
    }

    /**
     * 크게 틀 방송 하나. 원하는 것이 똑같이 맞으면 최근 5분에 채팅이 많은 방송이다.
     *
     * <p>품절된 상품으로는 부르지 않는다. "두꺼운 이불"에 얇은 이불 방송을 틀지 않게, 태그를 말했으면 하나는 맞고 반대인 것은 없어야 한다. 앞말("노트북 가방"의
     * "노트북")도 맞아야 한다. 종류의 일부("딸기")를 찾으면 그것이 맞아야 한다. 버튼으로 고른 가격을 벗어난 상품도 틀지 않는다.
     */
    @Transactional(readOnly = true)
    Optional<LiveHit> findLive(Understood wanted, Chosen chosen) {
        setPlanner();
        Conditions conditions = new Conditions(wanted, wanted, chosen, answers);
        // 방송 중인 상품부터 모으지 않으면, 맞는 것이 드물 때 DB가 상품 50만 개를 처음부터 훑는다.
        return jdbc.sql(
                        """
                        WITH on_air AS MATERIALIZED (
                            SELECT b.*, bp.product_id, bp.position
                            FROM broadcasts b JOIN broadcast_products bp ON bp.broadcast_id = b.id
                            WHERE b.status = 'LIVE')
                        SELECT %s, b.id AS broadcast_id, b.title, host.nickname, v.playback_url
                        FROM on_air b
                        JOIN members host ON host.id = b.host_id
                        JOIN products p ON p.id = b.product_id
                        LEFT JOIN product_kinds k ON k.id = p.kind_id
                        LEFT JOIN broadcast_videos v ON v.broadcast_id = b.id
                        WHERE %s AND %s AND %s AND %s AND %s AND %s
                        ORDER BY %s DESC,
                            (SELECT count(*) FROM chat_messages c
                             WHERE c.broadcast_id = b.id
                               AND c.sent_at > now() - INTERVAL '5 minutes') DESC,
                            b.started_at DESC, b.id DESC, b.position
                        LIMIT 1
                        """
                                .formatted(
                                        conditions.product,
                                        conditions.where,
                                        conditions.narrow,
                                        conditions.anyTag,
                                        conditions.front,
                                        conditions.notOpposite,
                                        conditions.inStock,
                                        conditions.match))
                .params(conditions.params)
                .query((row, number) ->
                        new LiveHit(
                                hit(row, wanted),
                                row.getString("title"),
                                row.getString("nickname"),
                                row.getString("playback_url")))
                .optional();
    }

    private static Hit hit(ResultSet row, Understood wanted) throws SQLException {
        Boolean[] answered = (Boolean[]) row.getArray("answered").getArray();
        return new Hit(
                row.getLong("id"),
                row.getString("name"),
                row.getString("image_url"),
                row.getInt("price"),
                List.of((String[]) row.getArray("colors").getArray()),
                List.of((String[]) row.getArray("tags").getArray()),
                IntStream.range(0, answered.length)
                        .filter(i -> answered[i])
                        .mapToObj(wanted.tags()::get)
                        .collect(Collectors.toSet()),
                List.of((String[]) row.getArray("name_words").getArray()),
                row.getString("kind"),
                row.getBoolean("sold_out"),
                row.getBoolean("narrow"),
                row.getBoolean("front"),
                List.of((String[]) row.getArray("measured").getArray()),
                row.getString("opposite"),
                row.getObject("broadcast_id", Long.class));
    }

    /** 손님의 말은 모두 값으로 넘긴다. SQL에 이어 붙이는 것은 여기서 정한 글자뿐이다. */
    static class Conditions {

        final Map<String, Object> params = new HashMap<>();
        private final AnswerWords answerWords;

        /** 하나라도 어기면 보여 주지 않는다. */
        final String where;

        /** {@link #where}에 더해 원하는 것이 모두 맞다. */
        final String perfect;

        final String narrow;
        final String anyTag;
        final String front;

        /** 찾는 것과 반대인 상품이 아니다. */
        final String notOpposite;

        /** 손님이 말한 색과 크기를 지금 살 수 있다. */
        final String inStock;

        /** 원하는 것이 많이 맞을수록 큰 수. 모두 맞으면 {@link #perfectMatch}다. */
        final String match;

        final int perfectMatch;

        /** 똑같이 맞는 상품이다. {@link SearchService}의 {@code fits}와 같다. */
        final String fits;

        /** 맞는 것이 없어 풀어 둔 조건이 있다. */
        final boolean isLoose;

        /** 상품에서 읽는 칸. */
        final String product;

        Conditions(Understood wanted, AnswerWords answerWords) {
            this(wanted, wanted, Chosen.NOTHING, answerWords);
        }

        Conditions(Understood wanted, Understood wished, Chosen chosen, AnswerWords answerWords) {
            this.answerWords = answerWords;
            isLoose = !wished.equals(wanted) && wished.canLoosen();
            anyTag = wanted.tags().isEmpty() ? "TRUE" : tagged("tags", wanted.tags(), wanted);
            narrow = narrow(wanted);
            List<String> filters = filters(wanted, chosen);
            Map<String, String> measures = measures(wished, isLoose);
            List<String> wishes = new ArrayList<>();
            if (isLoose) {
                wishes.addAll(measures.values());
            } else {
                filters.addAll(measures.values());
            }
            List<String> colors = colors(wished);
            List<String> names = named(wished);
            if (!isLoose) {
                filters.addAll(colors);
                filters.addAll(names);
            }
            if (wanted.kinds().isEmpty()) {
                filters.add(anyTag);
            }

            List<String> matched = new ArrayList<>(each("hint", wanted.hints()));
            if (isLoose) {
                matched.addAll(names);
            }
            for (int i = 0; i < wanted.tags().size(); i++) {
                matched.add(matchedTag(i, wanted));
            }
            List<String> fronts = new ArrayList<>();
            for (int i = 0; i < wanted.fronts().size(); i++) {
                fronts.add(front(i, wanted.fronts().get(i)));
            }
            front = fronts.isEmpty() ? "TRUE" : "(" + String.join(" AND ", fronts) + ")";

            // 반대인 말마다, 그 말에 맞으면서 찾는 말에는 맞지 않는 것. 둘 다 적은 상품은 반대가 아니다.
            Map<String, String> opposites = new LinkedHashMap<>();
            List<String> oppositeNarrow = wanted.opposite().narrow();
            if (!oppositeNarrow.isEmpty()) {
                opposites.put(
                        oppositeNarrow.getFirst(),
                        narrow("oppositeNarrow", oppositeNarrow, wanted) + " AND NOT " + narrow);
            }
            for (int i = 0; i < wanted.tags().size(); i++) {
                String opposite = wanted.opposite().tags().get(wanted.tags().get(i));
                if (opposite != null) {
                    String theirs = tagged("opposite" + i, List.of(opposite), wanted);
                    opposites.put(opposite, theirs + " AND NOT " + matchedTag(i, wanted));
                }
            }
            notOpposite =
                    opposites.isEmpty()
                            ? "TRUE"
                            : "NOT ((" + String.join(") OR (", opposites.values()) + "))";

            // 종류를 말하지 않았으면 태그는 이미 where가 거른다. 상품 수만 개에 두 번 셈하지 않는다.
            String byTag = wanted.kinds().isEmpty() ? "TRUE" : anyTag;
            fits = String.join(" AND ", narrow, front, notOpposite, byTag);

            List<String> all = new ArrayList<>(filters);
            all.addAll(matched);
            all.add(front);
            all.add(narrow);
            // 앞에 적은 것이 맞는 상품이 늘 먼저다. 처음 넷이 맞아야 찾은 것이고, 아니면 비슷한 것이라 그 뒤에 온다.
            List<List<String>> digits = new ArrayList<>();
            digits.add(wanted.narrow().isEmpty() ? List.of() : List.of(narrow));
            // "롱패딩"에 숏패딩은 길이를 적지 않은 패딩보다도 뒤에 온다.
            digits.add(opposites.isEmpty() ? List.of() : List.of(notOpposite));
            // "노트북 태블릿 파우치"에 둘 다 맞는 것이 없으면 하나라도 맞는 것이 앞에 온다.
            digits.add(fronts);
            // 다 맞는 것이 없어 풀었으면 가격과 크기, 그다음 색이 맞는 것이 앞에 온다. 색은 바꿔 볼 수 있어도 안 맞는 옷은 못 입는다(docs/adr.md
            // #353).
            digits.add(wishes);
            digits.add(isLoose ? colors : List.of());
            // "니트에 받쳐 입을 얇은 셔츠"에 니트만 맞는 것이 얇은 셔츠보다 앞에 오지 않게 한다.
            digits.add(wanted.tags().isEmpty() ? List.of() : List.of(anyTag));
            if (!wanted.likelyKinds().isEmpty()) {
                params.put("likely", wanted.likelyKinds());
                all.add("p.kind_id IN (:likely)");
                digits.add(List.of("p.kind_id IN (:likely)"));
            }
            if (!wanted.kinds().isEmpty()) {
                params.put("kinds", wanted.kinds());
                all.add("p.kind_id IN (:kinds)");
                digits.add(List.of("p.kind_id IS NOT NULL"));
                filters.addFirst(kinds(wanted.kindWords()));
            }
            digits.add(matched);
            // 상수만 적으면 ORDER BY가 몇 번째 칸인지로 읽는다.
            String score = "0::int";
            int most = 0;
            for (List<String> digit : digits) {
                if (!digit.isEmpty()) {
                    score = "(%s) * %d + %s".formatted(score, digit.size() + 1, count(digit));
                    most = most * (digit.size() + 1) + digit.size();
                }
            }
            match = score;
            perfectMatch = most;
            where = filters.isEmpty() ? "TRUE" : String.join(" AND ", filters);
            perfect = String.join(" AND ", all);

            inStock = option(wanted, " AND o.stock > 0");
            product =
                    """
                    p.id, p.name, p.image_url, p.price, p.colors, p.tags, p.name_words, k.name AS kind,
                    NOT %s AS sold_out, %s AS narrow, %s AS front, %s AS measured, %s AS opposite,
                    ARRAY[%s]::boolean[] AS answered\
                    """
                            .formatted(
                                    inStock,
                                    narrow,
                                    front,
                                    measured(measures),
                                    named(opposites),
                                    IntStream.range(0, wanted.tags().size())
                                            .mapToObj(i -> answered(i, wanted))
                                            .collect(Collectors.joining(", ")));
        }

        /** 맞는 조건의 이름. 맞는 것이 없으면 NULL이다. */
        private String named(Map<String, String> conditions) {
            if (conditions.isEmpty()) {
                return "NULL::text";
            }
            StringBuilder cases = new StringBuilder("CASE");
            conditions.forEach((name, condition) -> {
                String param = "named" + params.size();
                params.put(param, name);
                cases.append(" WHEN ")
                        .append(condition)
                        .append(" THEN :")
                        .append(param)
                        .append("::text");
            });
            return cases.append(" END").toString();
        }

        private String matchedTag(int number, Understood wanted) {
            return tagged("tag" + number, List.of(wanted.tags().get(number)), wanted);
        }

        private static String count(List<String> conditions) {
            return conditions.stream()
                    .map(each -> "((" + each + ") IS TRUE)::int")
                    .collect(Collectors.joining(" + "));
        }

        private List<String> colors(Understood wanted) {
            if (wanted.colors().isEmpty()) {
                return List.of();
            }
            params.put("colors", wanted.colors());
            return List.of("p.colors && ARRAY[:colors]::text[]");
        }

        /**
         * 손님이 말한 가격, 크기, 무게. 손님에게 보이는 이름마다 조건 하나다.
         *
         * @param isLoose 색은 달라도 된다. 그 크기를 지금 살 수 있는지만 본다
         */
        private Map<String, String> measures(Understood wanted, boolean isLoose) {
            Map<String, String> measures = new LinkedHashMap<>();
            Price price = wanted.price();
            if (!price.equals(Price.ANY)) {
                measures.put("가격", between("min", price.min(), "max", price.max()));
            }
            if (!wanted.specs().sizes().isEmpty()) {
                measures.put(
                        "크기",
                        isLoose
                                ? option(wanted.withColorWords(ColorWords.NONE), " AND o.stock > 0")
                                : option(wanted, ""));
            }
            Amount amount = wanted.specs().amount();
            if (amount != null) {
                measures.put(amount.unit().equals("g") ? "무게" : "용량", amount(amount));
            }
            return measures;
        }

        /** 양쪽 끝도 들어간다. {@code null}인 쪽은 보지 않는다. */
        private String between(String minName, Integer min, String maxName, Integer max) {
            List<String> range = new ArrayList<>();
            if (min != null) {
                range.add("p.price >= :" + minName + "Price");
                params.put(minName + "Price", min);
            }
            if (max != null) {
                range.add("p.price <= :" + maxName + "Price");
                params.put(maxName + "Price", max);
            }
            return "(" + String.join(" AND ", range) + ")";
        }

        /** 맞는 것의 이름만 남긴 배열. 이름은 여기서 정한 글자뿐이라 SQL에 그대로 적는다. */
        private static String measured(Map<String, String> measures) {
            return measures.entrySet().stream()
                    .map(each ->
                            "CASE WHEN %s THEN '%s' END".formatted(each.getValue(), each.getKey()))
                    .collect(Collectors.joining(", ", "array_remove(ARRAY[", "]::text[], NULL)"));
        }

        /** 풀지 않는 조건. 빼 달라고 한 것과 버튼으로 고른 가격이다. */
        private List<String> filters(Understood wanted, Chosen chosen) {
            List<String> filters = new ArrayList<>();
            if (chosen.minPrice() != null || chosen.maxPrice() != null) {
                filters.add(
                        between("chosenMin", chosen.minPrice(), "chosenMax", chosen.maxPrice()));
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
                filters.add(notNarrow(wanted));
            }
            if (!wanted.not().allergens().isEmpty()) {
                filters.add(without(wanted.not().allergens(), params));
            }
            if (!wanted.not().price().equals(Price.ANY)) {
                filters.add("p.price NOT BETWEEN :notMinPrice AND :notMaxPrice");
                params.put("notMinPrice", wanted.not().price().min());
                params.put("notMaxPrice", wanted.not().price().max());
            }
            return filters;
        }

        /**
         * 그 재료가 어디에도 적혀 있지 않다. 이름과 설명에만 적었거나 "같은 시설에서 만들어요"라고만 적었어도 뺀다.
         *
         * <p>재료를 아예 적지 않은 상품은 들어 있는지 알 수 없어 함께 뺀다.
         */
        static String without(List<Allergen> allergens, Map<String, Object> params) {
            params.put(
                    "allergens",
                    allergens.stream().map(Allergen::written).collect(Collectors.joining("|")));
            return """
            (COALESCE(p.details ->> 'ingredients', p.details ->> 'safety', p.details ->> 'chemicals') !~ '^[^,]*(참조|참고)[^,]*$'
             AND (p.kind_id IS NULL
                  OR p.kind_id NOT IN (SELECT id FROM product_kinds WHERE name ~ :allergens))
             AND lower(concat_ws(' ', p.name, array_to_string(p.tags, ' '), p.details, p.material, p.description))
                 !~ :allergens)\
            """;
        }

        /** 손님이 말한 색과 크기를 함께 가진 옵션이 있다. "검정 M"에 검정 L과 흰색 M만 있으면 맞지 않는다. */
        private String option(Understood wanted, String more) {
            StringBuilder option =
                    new StringBuilder(
                            "EXISTS (SELECT 1 FROM product_options o WHERE o.product_id = p.id");
            ColorWords color = wanted.specs().color();
            if (!color.words().isEmpty()) {
                params.put("colorWords", color.words());
                params.put("otherColors", color.others());
                option.append(
                        """
                         AND (o.color IS NULL OR EXISTS (
                            SELECT 1 FROM regexp_split_to_table(lower(normalize(o.color, NFKC)), '[^0-9a-z가-힣]+') AS written
                            WHERE written LIKE ANY (ARRAY[:colorWords]::text[])
                              AND NOT written LIKE ANY (ARRAY[:otherColors]::text[])))\
                        """);
            }
            if (!wanted.specs().sizes().isEmpty()) {
                params.put("sizes", wanted.specs().sizes());
                option.append(" AND ").append(Sizes.OF_OPTION).append(" IN (:sizes)");
            }
            // OFFSET 0이 없으면 DB가 옵션 백만 줄을 먼저 훑어 상품과 맞춘다. 상품마다 그 상품의 옵션만 보게 한다.
            return option.append(more).append(" OFFSET 0)").toString();
        }

        private String amount(Amount amount) {
            // 음식의 양은 무게로 묻고 g이나 ml로 적는다.
            String written = amount.unit().equals("g") ? WEIGHT : VOLUME;
            List<String> range = new ArrayList<>();
            if (amount.min() != null) {
                range.add(written + (amount.min().itself() ? " >= " : " > ") + ":minAmount");
                params.put("minAmount", amount.min().value());
            }
            if (amount.max() != null) {
                range.add(written + (amount.max().itself() ? " <= " : " < ") + ":maxAmount");
                params.put("maxAmount", amount.max().value());
            }
            String fits = String.join(" AND ", range);
            if (!amount.isExact()) {
                return "(" + fits + ")";
            }
            params.put("amountWords", amount.asWords());
            // "500g 두 팩"이라고 이름을 짓고 무게를 1kg이라고 적었으면 1kg이다.
            return "(%s OR (%s IS NULL AND p.name_words && ARRAY[:amountWords]::text[]))"
                    .formatted(fits, written);
        }

        /** 기업이 상품 정보에 이렇게 답했다. */
        private String answers(String name, List<String> answers) {
            List<String> any = new ArrayList<>();
            for (int i = 0; i < answers.size(); i++) {
                any.add("p.details @> :%sAnswer%d::jsonb".formatted(name, i));
                params.put(name + "Answer" + i, answers.get(i));
            }
            return any.isEmpty() ? "FALSE" : String.join(" OR ", any);
        }

        private String answered(int tag, Understood wanted) {
            return answers("tag" + tag, wanted.wordsOf(wanted.tags().get(tag)).answers());
        }

        private String kinds(List<String> words) {
            if (words.isEmpty()) {
                return "p.kind_id IN (:kinds)";
            }
            params.put("kindWords", words);
            params.put("kindWord", String.join("", words));
            return OF_KINDS;
        }

        /** 태그를 하나라도 달았거나, 이름에 그 태그를 뜻하는 말이 낱말로 있거나, 상품 정보에 그렇게 답했다. */
        private String tagged(String name, List<String> tags, Understood wanted) {
            Set<String> onTag = new LinkedHashSet<>();
            Set<String> inName = new LinkedHashSet<>();
            Set<String> answers = new LinkedHashSet<>();
            for (String tag : tags) {
                TagWords words = wanted.wordsOf(tag);
                onTag.addAll(words.onTag());
                inName.addAll(words.inName());
                answers.addAll(words.answers());
            }
            List<String> any = new ArrayList<>();
            any.add("p.tags && ARRAY[:%s]::text[]".formatted(name));
            params.put(name, onTag);
            if (!inName.isEmpty()) {
                any.add("p.name_words && ARRAY[:%sWords]::text[]".formatted(name));
                params.put(name + "Words", inName);
            }
            any.addAll(spaced(name + "Spaced", inName));
            if (!answers.isEmpty()) {
                any.add(answers(name, List.copyOf(answers)));
            }
            return "(" + String.join(" OR ", any) + ")";
        }

        /** 이름을 붙여서 견주면 색인을 못 써 5만 개짜리 종류에서 0.2초가 더 걸린다. */
        private List<String> spaced(String name, Set<String> words) {
            List<String> any = new ArrayList<>();
            Set<String> firsts = new LinkedHashSet<>();
            for (String word : words) {
                for (List<String> parts : Understood.spaced(word)) {
                    String param = name + any.size();
                    any.add("p.name_words @> ARRAY[:%s]::text[]".formatted(param));
                    params.put(param, parts);
                    firsts.add(parts.getFirst());
                }
            }
            if (any.isEmpty()) {
                return any;
            }
            // 뜻이 같은 말이 많으면 자리가 백 개를 넘는다. 앞 조각이 하나라도 있는 이름만 자리마다 본다.
            params.put(name + "Firsts", firsts);
            return List.of(
                    "(p.name_words && ARRAY[:%sFirsts]::text[] AND (%s))"
                            .formatted(name, String.join(" OR ", any)));
        }

        /**
         * 이름이나 태그에 있거나, 상품 정보에 그렇게 답했다. 이름은 띄어쓰기가 제각각이라 붙여서 견준다. "배"는 "배송"에도 있어 한 글자는 낱말이 같을 때만 맞다.
         *
         * <p>"롱 코트"처럼 띄운 말은 "롱 울 코트"를 찾으려는 것이다. 코트인지는 종류로 이미 알아 앞의 낱말만 본다.
         */
        private String narrow(Understood wanted) {
            String part = narrow("narrow", wanted.narrow(), wanted);
            if (wanted.wholeKinds().isEmpty()) {
                return part;
            }
            params.put("wholeKinds", wanted.wholeKinds());
            return "(p.kind_id IN (:wholeKinds) OR " + part + ")";
        }

        private String narrow(String name, List<String> words, Understood wanted) {
            List<String> any = written(name, words);
            any.addAll(confirmed(name, words, wanted));
            return any.isEmpty() ? "TRUE" : "(" + String.join(" OR ", any) + ")";
        }

        /** 이름이나 태그에 그 말이 있다. 뜻이 같은 말이 열 개쯤 되어, 말마다 이름을 다시 붙이지 않고 한 번에 견준다. */
        private List<String> written(String name, List<String> words) {
            List<String> whole = new ArrayList<>();
            List<String> letters = new ArrayList<>();
            List<String> parts = new ArrayList<>();
            List<String> apart = new ArrayList<>();
            for (String word : words) {
                int space = word.indexOf(' ');
                if (space > 0) {
                    apart.add(word.substring(0, space));
                    continue;
                }
                whole.add(word);
                if (word.length() == 1) {
                    letters.add(word);
                } else {
                    parts.add("%" + word + "%");
                }
            }
            List<String> any = new ArrayList<>();
            addAny(any, "p.tags && %s", name + "Tags", whole);
            addAny(any, "p.name_words && %s", name + "Letters", letters);
            addAny(any, "replace(lower(p.name), ' ', '') LIKE ANY (%s)", name + "Parts", parts);
            addAny(any, "(p.kind_id IS NOT NULL AND p.name_words && %s)", name + "Apart", apart);
            return any;
        }

        private void addAny(List<String> any, String condition, String param, List<String> words) {
            if (!words.isEmpty()) {
                any.add(condition.formatted("ARRAY[:" + param + "]::text[]"));
                params.put(param, words);
            }
        }

        /** 그 말에 맞는 답을 했거나, 그 말을 대신하는 태그에 맞다. 그 종류의 상품에서만 옳다. */
        private List<String> confirmed(String name, List<String> words, Understood wanted) {
            List<String> any = new ArrayList<>();
            List<String> fits = answerWords.answersOf(words);
            if (!fits.isEmpty()) {
                any.add(answers(name, fits));
            }
            List<String> tags = answerWords.tagsOf(words);
            if (!tags.isEmpty()) {
                any.add(tagged(name + "Tag", tags, wanted));
            }
            return any;
        }

        /** "롱패딩 말고 코트"에서 기장이 길다고 답한 코트까지 빼지 않게, 답은 그 말의 종류에서만 본다. */
        private String notNarrow(Understood wanted) {
            List<String> words = wanted.not().narrow();
            List<String> any = written("notNarrow", words);
            List<String> confirmed = confirmed("notNarrow", words, wanted);
            if (!confirmed.isEmpty()) {
                params.put("notNarrowWords", words);
                any.add(
                        """
                        (p.kind_id IN (SELECT kind_id FROM search_words
                                       WHERE meaning = 'KIND' AND word IN (:notNarrowWords))
                         AND (%s))\
                        """
                                .formatted(String.join(" OR ", confirmed)));
            }
            return "NOT (" + String.join(" OR ", any) + ")";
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
            if (!front.answers().isEmpty()) {
                any.add(answers(prefix, front.answers()));
            }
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

        /** 이름이나 태그에 그대로 있어야 하는 말. 이름에는 "법랑 냄비"나 "법랑 전골냄비"로도 적는다. 냄비인지는 종류로 이미 안다. */
        private List<String> named(Understood wanted) {
            List<String> filters = each("name", wanted.names());
            String kind = String.join("", wanted.kindWords());
            for (int i = 0; i < filters.size(); i++) {
                List<String> any = new ArrayList<>(List.of(filters.get(i)));
                for (List<String> parts : Understood.spaced(wanted.names().get(i))) {
                    boolean beforeKind = parts.getLast().equals(kind);
                    String param = "name" + i + "Part" + any.size();
                    any.add("p.name_words @> ARRAY[:%s]::text[]".formatted(param));
                    params.put(param, beforeKind ? parts.subList(0, 1) : parts);
                    if (beforeKind) {
                        any.add("p.tags @> ARRAY[:%s]::text[]".formatted(param));
                    }
                }
                filters.set(i, "(" + String.join(" OR ", any) + ")");
            }
            return filters;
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
