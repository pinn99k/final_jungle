package com.tcomuse.product;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tcomuse.global.category.ProductCategory;
import com.tcomuse.product.ProductDetailResponse.LiveBroadcast;
import com.tcomuse.product.ProductDetailResponse.Option;
import java.io.UncheckedIOException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 누구나 둘러보는 상품을 읽는다. 기업이 자기 상품을 다루는 것은 {@link ProductStore}다. */
@Repository
public class ProductCatalogQuery {

    /** 목록에 놓인 상품. */
    record Placed(ProductCardResponse product, ProductPlace place) {}

    private record ProductRow(
            long id,
            String name,
            String imageUrl,
            List<String> extraImageUrls,
            int price,
            long companyId,
            String companyNickname,
            boolean soldOut,
            Long kindId,
            String description,
            ProductDetails details) {}

    private static final TypeReference<Map<String, JsonNode>> ANSWERS = new TypeReference<>() {};

    private final JdbcClient jdbc;
    private final ObjectMapper json;
    private final ProductForms forms;

    ProductCatalogQuery(JdbcClient jdbc, ObjectMapper json, ProductForms forms) {
        this.jdbc = jdbc;
        this.json = json;
        this.forms = forms;
    }

    /**
     * {@code after} 다음 상품을 {@code sort} 순서로 {@code limit}개. 몇 번째부터인지가 아니라 마지막에 준 상품의 자리로 이어 읽는다.
     * 상품이 50만 개여도 뒤쪽이 느려지지 않고(R-111), 읽는 사이에 새 상품이 올라와도 같은 상품이 두 번 나오지 않는다.
     *
     * <p>인기순은 보는 사이에 누가 사면 자리가 바뀐다. 그 상품은 다음 묶음에 또 있거나 빠질 수 있다.
     */
    List<Placed> find(ProductFilter filter, ProductSort sort, ProductPlace after, int limit) {
        // PostgreSQL의 글자에는 NUL을 담지 못해 묻기만 해도 오류가 난다. 그런 이름의 카테고리는 없다.
        if (filter.category() != null && filter.category().indexOf('\0') >= 0) {
            return List.of();
        }
        Map<String, Object> params = new HashMap<>();
        params.put("key", after.key());
        params.put("id", after.id());
        params.put("limit", limit);
        String page =
                switch (sort) {
                    case NEWEST -> newest(filter, "id < :id", params);
                    case TRENDING ->
                            mostBought(
                                    "AND r.ordered_at > now() - INTERVAL '7 days'",
                                    after,
                                    filter,
                                    params);
                    case POPULAR -> mostBought("", after, filter, params);
                    // 앞의 조건이 있어야 가격 색인(ix_products_price)을 앞에서부터 건너뛴다.
                    case PRICE_LOW ->
                            byPrice(
                                    "p.price >= :key AND (p.price > :key OR p.id < :id)",
                                    "p.price, p.id DESC",
                                    filter,
                                    params);
                    case PRICE_HIGH ->
                            byPrice(
                                    "(p.price, p.id) < (:key, :id)",
                                    "p.price DESC, p.id DESC",
                                    filter,
                                    params);
                };
        return jdbc.sql(
                        """
                        SELECT p.id, p.name, p.image_url, p.price, c.nickname AS company_nickname,
                               NOT EXISTS (SELECT 1 FROM product_options o
                                           WHERE o.product_id = p.id AND o.stock > 0) AS sold_out,
                               (SELECT b.id FROM broadcasts b
                                JOIN broadcast_products bp ON bp.broadcast_id = b.id
                                WHERE b.status = 'LIVE' AND NOT b.trial AND bp.product_id = p.id
                                ORDER BY b.started_at DESC, b.id DESC
                                LIMIT 1) AS broadcast_id,
                               p.key
                        FROM (%s) p
                        JOIN members c ON c.id = p.company_id
                        ORDER BY p.key %s, p.id DESC
                        """
                                .formatted(page, sort == ProductSort.PRICE_LOW ? "ASC" : "DESC"))
                .params(params)
                .query((row, number) ->
                        new Placed(
                                new ProductCardResponse(
                                        row.getLong("id"),
                                        row.getString("name"),
                                        row.getString("image_url"),
                                        row.getInt("price"),
                                        row.getString("company_nickname"),
                                        row.getBoolean("sold_out"),
                                        row.getObject("broadcast_id", Long.class)),
                                new ProductPlace(row.getInt("key"), row.getLong("id"))))
                .list();
    }

    /**
     * 최근에 올린 것부터. 상품을 먼저 {@code limit}개로 자른 뒤 나머지를 붙인다. 한꺼번에 붙이면 상품을 많이 넣은 직후(통계가 아직 없을 때) 옵션 50만
     * 줄을 통째로 읽는다.
     *
     * <p>카테고리나 종류를 고르면 종류마다 최근 것 {@code limit}개만 색인({@code ix_products_kind})으로 읽어 합친다. 한꺼번에 거르면
     * 상품이 많은 카테고리는 모두 읽어 줄을 세우고, 적은 카테고리는 최근 것부터 50만 개를 훑는다.
     */
    private static String newest(ProductFilter filter, String where, Map<String, Object> params) {
        String prices = prices(filter, params);
        if (!filter.hasKinds()) {
            return """
            SELECT id, name, image_url, price, company_id, 0 AS key
            FROM published_products
            WHERE %s%s
            ORDER BY id DESC
            LIMIT :limit
            """
                    .formatted(where, prices);
        }
        return """
        SELECT each.*
        FROM (%s) k CROSS JOIN LATERAL (
            SELECT id, name, image_url, price, company_id, 0 AS key
            FROM published_products
            WHERE kind_id = k.id AND %s%s
            ORDER BY id DESC
            LIMIT :limit) each
        ORDER BY each.id DESC
        LIMIT :limit
        """
                .formatted(kinds(filter, params), where, prices);
    }

    /**
     * 최신순과 달리 종류마다 읽지 않는다. 가격 색인을 따라가며 고른 종류만 남기는 것이 빠르다. 종류마다 읽으면 가장 큰 카테고리(9만 개)에서 1초가 넘고, 이렇게 하면
     * 비싼 상품뿐인 카테고리를 낮은 가격순으로 보는 가장 나쁜 때에도 0.4초쯤이다(상품 50만 개).
     */
    private static String byPrice(
            String where, String order, ProductFilter filter, Map<String, Object> params) {
        return """
        SELECT p.id, p.name, p.image_url, p.price, p.company_id, p.price AS key
        FROM published_products p
        WHERE %s%s%s
        ORDER BY %s
        LIMIT :limit
        """
                .formatted(where, prices(filter, params), ofKinds(filter, params), order);
    }

    /**
     * 산 사람이 많은 것부터. 한 사람이 여러 번, 여러 개를 사도 한 번으로 세고, 산 것을 모두 취소했으면 세지 않는다. 산 사람이 없는 상품은 그 뒤에 최근 것부터
     * 온다.
     *
     * <p>볼 때마다 주문에서 센다. 언제 표로 옮길지는 docs/adr.md #353에 있다.
     */
    private static String mostBought(
            String since, ProductPlace after, ProductFilter filter, Map<String, Object> params) {
        params.put("unsoldId", after.key() == 0 ? after.id() : Long.MAX_VALUE);
        return """
        WITH sold AS MATERIALIZED (
            SELECT o.product_id, count(DISTINCT r.buyer_id)::int AS buyers
            FROM orders r
            JOIN order_items i ON i.order_id = r.id
            JOIN product_options o ON o.id = i.option_id
            WHERE r.status = 'PAID' AND i.canceled_quantity < i.quantity %s
            GROUP BY o.product_id)
        SELECT * FROM (
            (SELECT p.id, p.name, p.image_url, p.price, p.company_id, sold.buyers AS key
             FROM sold JOIN published_products p ON p.id = sold.product_id
             WHERE (sold.buyers, p.id) < (:key, :id)%s%s
             ORDER BY sold.buyers DESC, p.id DESC
             LIMIT :limit)
            UNION ALL
            (%s)) AS each
        ORDER BY each.key DESC, each.id DESC
        LIMIT :limit
        """
                .formatted(
                        since,
                        prices(filter, params),
                        ofKinds(filter, params),
                        newest(
                                filter,
                                "id < :unsoldId AND id NOT IN (SELECT product_id FROM sold)",
                                params));
    }

    private static String prices(ProductFilter filter, Map<String, Object> params) {
        String prices = "";
        if (filter.minPrice() != null) {
            prices += " AND price >= :minPrice";
            params.put("minPrice", filter.minPrice());
        }
        if (filter.maxPrice() != null) {
            prices += " AND price <= :maxPrice";
            params.put("maxPrice", filter.maxPrice());
        }
        return prices;
    }

    private static String ofKinds(ProductFilter filter, Map<String, Object> params) {
        return filter.hasKinds() ? " AND p.kind_id IN (" + kinds(filter, params) + ")" : "";
    }

    /** 고른 종류의 번호. 카테고리와 종류를 둘 다 고르면 둘 다 맞아야 한다. */
    private static String kinds(ProductFilter filter, Map<String, Object> params) {
        List<String> chosen = new ArrayList<>();
        if (filter.category() != null) {
            chosen.add(ProductCategory.OF_KIND + " = :category");
            params.put("category", filter.category());
        }
        if (filter.kindId() != null) {
            chosen.add("k.id = :kind");
            params.put("kind", filter.kindId());
        }
        return "SELECT k.id FROM product_kinds k WHERE " + String.join(" AND ", chosen);
    }

    /** 상품이 하나라도 있는 종류. 비어 있는 종류를 고르게 하지 않는다. */
    List<ProductKindResponse> findKinds() {
        return jdbc.sql(
                        """
                        SELECT k.id, %s AS category, k.domain, k.name
                        FROM product_kinds k
                        WHERE EXISTS (SELECT 1 FROM published_products p WHERE p.kind_id = k.id)
                        ORDER BY k.domain, k.name
                        """
                                .formatted(ProductCategory.OF_KIND))
                .query(ProductKindResponse.class)
                .list();
    }

    Optional<ProductDetailResponse> find(long id) {
        return findRow(id).map(this::describe);
    }

    /** 방송에 담은 상품은 지울 수 없어 늘 있다. */
    public ProductSheet findSheet(long id) {
        ProductRow row = findRow(id).orElseThrow();
        Map<String, JsonNode> answers = row.details().answers();
        ProductFacts facts = forms.read(row.kindId(), answers, stocks(findOptions(id)));
        List<ProductSheet.Blank> blanks =
                forms.of(row.kindId())
                        .questions()
                        .filter(question -> !answers.containsKey(question.key()))
                        .map(question ->
                                new ProductSheet.Blank(question.label(), question.options()))
                        .toList();
        return new ProductSheet(
                id,
                row.name(),
                forms.nameOf(row.kindId()).orElse(null),
                row.price(),
                row.description(),
                facts.features(),
                facts.notices(),
                blanks);
    }

    private Optional<ProductRow> findRow(long id) {
        return jdbc.sql(
                        """
                        SELECT p.id, p.name, p.image_url, p.extra_image_urls, p.price, p.company_id,
                               c.nickname AS company_nickname,
                               NOT EXISTS (SELECT 1 FROM product_options o
                                           WHERE o.product_id = p.id AND o.stock > 0) AS sold_out,
                               p.kind_id, p.description, p.material, p.care, p.size_guide,
                               p.details
                        FROM published_products p JOIN members c ON c.id = p.company_id
                        WHERE p.id = :id
                        """)
                .param("id", id)
                .query(this::readRow)
                .optional();
    }

    record Inspection(
            String kind,
            int price,
            String description,
            List<String> tags,
            List<ProductOption> options,
            ProductFacts facts,
            int photoCount,
            List<String> photoUrls) {}

    /** 판매가 중지돼도 운영자는 승인한 때와 같은 사진과 고시 정보를 대조할 수 있다. */
    Optional<Inspection> inspect(long productId) {
        return jdbc.sql(
                        """
                        SELECT p.id, 1 + cardinality(p.extra_image_urls) AS photo_count, p.price, ARRAY[p.image_url] || p.extra_image_urls AS urls,
                               k.name AS kind, p.tags, p.description, p.material, p.care, p.size_guide, p.details
                        FROM products p
                        LEFT JOIN product_kinds k ON k.id = p.kind_id
                        WHERE p.id = :id
                        """)
                .param("id", productId)
                .query((rs, n) -> {
                    var options =
                            findOptions(rs.getLong("id")).stream()
                                    .map(o -> new ProductOption(o.color(), o.size(), o.stock()))
                                    .toList();
                    String kind = rs.getString("kind");
                    return new Inspection(
                            kind,
                            rs.getInt("price"),
                            rs.getString("description"),
                            List.of((String[]) rs.getArray("tags").getArray()),
                            options,
                            forms.readWithKind(kind, readDetails(rs).answers(), options),
                            rs.getInt("photo_count"),
                            java.util.Arrays.stream((String[]) rs.getArray("urls").getArray())
                                    .map(url -> url.startsWith("/api/products/images/") ? "" : url)
                                    .toList());
                })
                .optional();
    }

    private ProductRow readRow(ResultSet row, int number) throws SQLException {
        return new ProductRow(
                row.getLong("id"),
                row.getString("name"),
                row.getString("image_url"),
                List.of((String[]) row.getArray("extra_image_urls").getArray()),
                row.getInt("price"),
                row.getLong("company_id"),
                row.getString("company_nickname"),
                row.getBoolean("sold_out"),
                row.getObject("kind_id", Long.class),
                row.getString("description"),
                readDetails(row));
    }

    private ProductDetails readDetails(ResultSet row) throws SQLException {
        return new ProductDetails(
                row.getString("material"),
                row.getString("care"),
                row.getString("size_guide"),
                readAnswers(row.getString("details")));
    }

    private Map<String, JsonNode> readAnswers(String details) {
        try {
            return json.readValue(details, ANSWERS);
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }
    }

    private ProductDetailResponse describe(ProductRow row) {
        List<Option> options = findOptions(row.id());
        ProductFacts facts = forms.read(row.kindId(), row.details().answers(), stocks(options));
        return new ProductDetailResponse(
                row.id(),
                row.name(),
                row.imageUrl(),
                row.extraImageUrls(),
                row.price(),
                row.companyId(),
                row.companyNickname(),
                row.soldOut(),
                facts.origin(),
                row.description(),
                facts.features(),
                facts.notices(),
                options,
                findLiveBroadcasts(row.id()));
    }

    private static List<ProductOption> stocks(List<Option> options) {
        return options.stream()
                .map(option -> new ProductOption(option.color(), option.size(), option.stock()))
                .toList();
    }

    /** 기업이 적은 순서대로. */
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

    /** 최근에 켠 방송이 앞에 온다. */
    private List<LiveBroadcast> findLiveBroadcasts(long productId) {
        return jdbc.sql(
                        """
                        SELECT b.id, b.title, host.nickname AS host_nickname
                        FROM broadcasts b
                        JOIN broadcast_products bp ON bp.broadcast_id = b.id
                        JOIN members host ON host.id = b.host_id
                        WHERE b.status = 'LIVE' AND NOT b.trial AND bp.product_id = :product
                        ORDER BY b.started_at DESC, b.id DESC
                        """)
                .param("product", productId)
                .query(LiveBroadcast.class)
                .list();
    }
}
