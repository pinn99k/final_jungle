package com.tcomuse.product;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tcomuse.product.ProductDetailResponse.LiveBroadcast;
import java.io.UncheckedIOException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 누구나 둘러보는 상품을 읽는다. 기업이 자기 상품을 다루는 것은 {@link ProductStore}다. */
@Repository
public class ProductCatalogQuery {

    private record ProductRow(
            long id,
            String name,
            String imageUrl,
            List<String> extraImageUrls,
            int price,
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
     * {@code before}보다 먼저 올린 상품을 최근 것부터 {@code limit}개. 몇 번째부터인지가 아니라 번호로 이어 읽는다. 상품이 50만 개여도 뒤쪽이
     * 느려지지 않고(R-111), 읽는 사이에 새 상품이 올라와도 같은 상품이 두 번 나오지 않는다.
     *
     * <p>상품을 먼저 {@code limit}개로 자른 뒤 나머지를 붙인다. 한꺼번에 붙이면 상품을 많이 넣은 직후(통계가 아직 없을 때) 옵션 50만 줄을 통째로
     * 읽는다.
     */
    List<ProductCardResponse> findBefore(long before, int limit) {
        return cards(
                """
                SELECT id, name, image_url, price, company_id
                FROM products
                WHERE id < :before
                ORDER BY id DESC
                LIMIT :limit
                """,
                Map.of("before", before, "limit", limit));
    }

    /**
     * {@link #findBefore}와 같은데 카테고리나 종류를 고른 것. 둘 다 고르면 둘 다 맞아야 한다.
     *
     * <p>종류마다 최근 것 {@code limit}개만 색인({@code ix_products_kind})으로 읽어 합친다. 한꺼번에 거르면 상품이 많은 카테고리는 모두
     * 읽어 줄을 세우고, 적은 카테고리는 최근 것부터 50만 개를 훑는다.
     */
    List<ProductCardResponse> findBefore(long before, int limit, String category, Long kindId) {
        // PostgreSQL의 글자에는 NUL을 담지 못해 묻기만 해도 오류가 난다. 그런 이름의 카테고리는 없다.
        if (category != null && category.indexOf('\0') >= 0) {
            return List.of();
        }
        Map<String, Object> params = new HashMap<>();
        params.put("before", before);
        params.put("limit", limit);
        params.put("category", category);
        params.put("kind", kindId);
        return cards(
                """
                SELECT each.*
                FROM product_kinds k CROSS JOIN LATERAL (
                    SELECT id, name, image_url, price, company_id
                    FROM products
                    WHERE kind_id = k.id AND id < :before
                    ORDER BY id DESC
                    LIMIT :limit) each
                WHERE (:category::text IS NULL OR %s = :category)
                  AND (:kind::bigint IS NULL OR k.id = :kind)
                ORDER BY each.id DESC
                LIMIT :limit
                """
                        .formatted(ProductCategory.OF_KIND),
                params);
    }

    /** 상품이 하나라도 있는 종류. 비어 있는 종류를 고르게 하지 않는다. */
    List<ProductKindResponse> findKinds() {
        return jdbc.sql(
                        """
                        SELECT k.id, %s AS category, k.domain, k.name
                        FROM product_kinds k
                        WHERE EXISTS (SELECT 1 FROM products p WHERE p.kind_id = k.id)
                        ORDER BY k.domain, k.name
                        """
                                .formatted(ProductCategory.OF_KIND))
                .query(ProductKindResponse.class)
                .list();
    }

    /** {@code page}가 고른 상품에 파는 기업, 품절, 방송을 붙인다. */
    private List<ProductCardResponse> cards(String page, Map<String, ?> params) {
        return jdbc.sql(
                        """
                        SELECT p.id, p.name, p.image_url, p.price, c.nickname AS company_nickname,
                               NOT EXISTS (SELECT 1 FROM product_options o
                                           WHERE o.product_id = p.id AND o.stock > 0) AS sold_out,
                               (SELECT b.id FROM broadcasts b
                                JOIN broadcast_products bp ON bp.broadcast_id = b.id
                                WHERE b.status = 'LIVE' AND bp.product_id = p.id
                                ORDER BY b.started_at DESC, b.id DESC
                                LIMIT 1) AS broadcast_id
                        FROM (%s) p
                        JOIN members c ON c.id = p.company_id
                        ORDER BY p.id DESC
                        """
                                .formatted(page))
                .params(params)
                .query(ProductCardResponse.class)
                .list();
    }

    Optional<ProductDetailResponse> find(long id) {
        return findRow(id).map(this::describe);
    }

    /** 방송에 담은 상품은 지울 수 없어 늘 있다. */
    public ProductSheet findSheet(long id) {
        ProductRow row = findRow(id).orElseThrow();
        Map<String, JsonNode> answers = row.details().answers();
        List<ProductOption> options = findOptions(id);
        ProductFacts facts = forms.read(row.kindId(), answers, options);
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
                options,
                facts.features(),
                facts.notices(),
                blanks);
    }

    private Optional<ProductRow> findRow(long id) {
        return jdbc.sql(
                        """
                        SELECT p.id, p.name, p.image_url, p.extra_image_urls, p.price,
                               c.nickname AS company_nickname,
                               NOT EXISTS (SELECT 1 FROM product_options o
                                           WHERE o.product_id = p.id AND o.stock > 0) AS sold_out,
                               p.kind_id, p.description, p.material, p.care, p.size_guide,
                               p.details
                        FROM products p JOIN members c ON c.id = p.company_id
                        WHERE p.id = :id
                        """)
                .param("id", id)
                .query(this::readRow)
                .optional();
    }

    private ProductRow readRow(ResultSet row, int number) throws SQLException {
        return new ProductRow(
                row.getLong("id"),
                row.getString("name"),
                row.getString("image_url"),
                List.of((String[]) row.getArray("extra_image_urls").getArray()),
                row.getInt("price"),
                row.getString("company_nickname"),
                row.getBoolean("sold_out"),
                row.getObject("kind_id", Long.class),
                row.getString("description"),
                new ProductDetails(
                        row.getString("material"),
                        row.getString("care"),
                        row.getString("size_guide"),
                        readAnswers(row.getString("details"))));
    }

    private Map<String, JsonNode> readAnswers(String details) {
        try {
            return json.readValue(details, ANSWERS);
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }
    }

    private ProductDetailResponse describe(ProductRow row) {
        ProductFacts facts =
                forms.read(row.kindId(), row.details().answers(), findOptions(row.id()));
        return new ProductDetailResponse(
                row.id(),
                row.name(),
                row.imageUrl(),
                row.extraImageUrls(),
                row.price(),
                row.companyNickname(),
                row.soldOut(),
                facts.origin(),
                row.description(),
                facts.features(),
                facts.notices(),
                findLiveBroadcasts(row.id()));
    }

    /** 기업이 적은 순서대로. */
    private List<ProductOption> findOptions(long productId) {
        return jdbc.sql(
                        """
                        SELECT color, size, stock FROM product_options
                        WHERE product_id = :product ORDER BY id
                        """)
                .param("product", productId)
                .query(ProductOption.class)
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
                        WHERE b.status = 'LIVE' AND bp.product_id = :product
                        ORDER BY b.started_at DESC, b.id DESC
                        """)
                .param("product", productId)
                .query(LiveBroadcast.class)
                .list();
    }
}
