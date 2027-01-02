package com.tcomuse.product;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Types;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** 기업이 자기 상품을 올리고 읽는다. */
@Repository
class ProductStore {

    private final JdbcClient jdbc;
    private final ObjectMapper json;

    ProductStore(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** 최근에 올린 상품이 앞에 온다. */
    List<MyProductResponse> findAll(long companyId) {
        return jdbc.sql(
                        """
                        SELECT p.id, p.name, p.image_url, p.price,
                               (SELECT COALESCE(sum(o.stock), 0) FROM product_options o
                                WHERE o.product_id = p.id) AS stock
                        FROM published_products p
                        WHERE p.company_id = :company
                        ORDER BY p.id DESC
                        """)
                .param("company", companyId)
                .query(MyProductResponse.class)
                .list();
    }

    record ModelTarget(String photo, int extraPhotos) {}

    Optional<ModelTarget> lockModelTarget(long id, long companyId) {
        return jdbc.sql(
                        """
                        SELECT image_url, cardinality(extra_image_urls)
                        FROM published_products
                        WHERE id = :id AND company_id = :company
                        FOR UPDATE
                        """)
                .param("id", id)
                .param("company", companyId)
                .query((row, n) -> new ModelTarget(row.getString(1), row.getInt(2)))
                .optional();
    }

    void markModel(long id, ProductFile photo) {
        jdbc.sql("UPDATE products SET image_url = :url WHERE id = :id")
                .param("url", photo.photoUrl(true))
                .param("id", id)
                .update();
    }

    boolean canReadModel(String photo, Long broadcastId, Long memberId) {
        if (broadcastId == null) {
            return memberId != null
                    && jdbc.sql(
                                    "SELECT EXISTS (SELECT 1 FROM published_products WHERE company_id = :company AND image_url = :photo)")
                            .param("company", memberId)
                            .param("photo", photo)
                            .query(Boolean.class)
                            .single();
        }
        return jdbc.sql(
                        """
                        SELECT EXISTS (
                            SELECT 1 FROM broadcasts b
                            JOIN broadcast_products bp ON bp.broadcast_id = b.id
                            JOIN published_products p ON p.id = bp.product_id
                            WHERE b.id = :broadcast AND b.ai_hosted AND b.status = 'LIVE'
                              AND p.image_url = :photo)
                        """)
                .param("broadcast", broadcastId)
                .param("photo", photo)
                .query(Boolean.class)
                .single();
    }

    /** 이 요청 번호로 이미 올린 상품. 그사이 팔려 재고가 줄었으면 다르다고 하지만, 이미 올라갔다고 알려 주는 것은 맞다. */
    Optional<AddedBefore> findAdded(long companyId, UUID requestId, ProductToAdd product) {
        return bind(
                        """
                        SELECT p.id, p.name, p.image_url, p.price,
                               (SELECT COALESCE(sum(o.stock), 0) FROM product_options o
                                WHERE o.product_id = p.id) AS stock,
                               (p.name, p.price, p.description, p.material, p.care, p.size_guide,
                                p.details, p.kind_id, p.colors, p.tags, p.photos_hash,
                                (SELECT jsonb_agg(jsonb_build_array(o.color, o.size, o.stock) ORDER BY o.id)
                                 FROM product_options o WHERE o.product_id = p.id))
                               IS NOT DISTINCT FROM
                               (:name, :price, :description, :material, :care, :sizeGuide,
                                :details::jsonb, :kind, :colors::text[], :tags::text[],
                                :photosHash,
                                :options::jsonb) AS same
                        FROM products p
                        WHERE p.company_id = :company AND p.request_id = :request
                        """,
                        companyId,
                        requestId,
                        product)
                .query((row, number) ->
                        new AddedBefore(
                                new MyProductResponse(
                                        row.getLong("id"),
                                        row.getString("name"),
                                        row.getString("image_url"),
                                        row.getInt("price"),
                                        row.getInt("stock")),
                                row.getBoolean("same")))
                .optional();
    }

    /**
     * 상품과, 재고를 담는 옵션(docs/adr.md #142)을 함께 넣는다.
     *
     * <p>{@code color}는 이 서버가 읽지 않는다. 배포를 되돌리면 전의 서버가 색을 찾을 때 읽는다.
     *
     * @return 같은 순간에 온 같은 요청이 먼저 저장됐으면 비어 있다
     */
    @Transactional
    Optional<MyProductResponse> add(
            long companyId, UUID requestId, ProductToAdd product, List<String> imageUrls) {
        String imageUrl = imageUrls.getFirst();
        Optional<Long> id =
                bind(
                                """
                                INSERT INTO products
                                    (company_id, request_id, name, image_url, extra_image_urls, price,
                                     description, material, care, size_guide, details, kind_id, color,
                                     colors, tags, photos_hash, created_at)
                                VALUES
                                    (:company, :request, :name, :imageUrl, :extraImageUrls, :price,
                                     :description, :material, :care, :sizeGuide, :details::jsonb, :kind,
                                     (:colors::text[])[1], :colors, :tags, :photosHash, now())
                                ON CONFLICT (company_id, request_id) WHERE request_id IS NOT NULL
                                DO NOTHING
                                RETURNING id
                                """,
                                companyId,
                                requestId,
                                product)
                        .param("imageUrl", imageUrl)
                        .param("extraImageUrls", imageUrls.stream().skip(1).toArray(String[]::new))
                        .query(Long.class)
                        .optional();
        return id.map(added -> {
            addOptions(added, product.options());
            int stock = product.options().stream().mapToInt(ProductOption::stock).sum();
            return new MyProductResponse(added, product.name(), imageUrl, product.price(), stock);
        });
    }

    /** 번호가 적은 순서대로 붙어, 손님에게도 그 순서로 보인다. */
    private void addOptions(long productId, List<ProductOption> options) {
        jdbc.sql(
                        """
                        INSERT INTO product_options (product_id, color, size, stock)
                        SELECT :product, color, size, stock
                        FROM unnest(:colors::text[], :sizes::text[], :stocks::int[])
                            WITH ORDINALITY AS written (color, size, stock, place)
                        ORDER BY place
                        """)
                .param("product", productId)
                .param("colors", options.stream().map(ProductOption::color).toArray(String[]::new))
                .param("sizes", options.stream().map(ProductOption::size).toArray(String[]::new))
                .param("stocks", options.stream().map(ProductOption::stock).toArray(Integer[]::new))
                .update();
    }

    private JdbcClient.StatementSpec bind(
            String sql, long companyId, UUID requestId, ProductToAdd product) {
        ProductDetails details = product.details();
        return jdbc.sql(sql)
                .param("company", companyId)
                .param("request", requestId)
                .param("name", product.name())
                .param("price", product.price())
                .param("description", product.description())
                .param("material", details.material())
                .param("care", details.care())
                .param("sizeGuide", details.sizeGuide())
                .param("details", json.valueToTree(details.others()).toString())
                .param("kind", product.kindId(), Types.BIGINT)
                .param("colors", product.colors().toArray(String[]::new))
                .param("tags", product.tags().toArray(String[]::new))
                .param("photosHash", product.photosHash())
                .param(
                        "options",
                        json.valueToTree(
                                        product.options().stream()
                                                .map(option ->
                                                        Arrays.asList(
                                                                option.color(),
                                                                option.size(),
                                                                option.stock()))
                                                .toList())
                                .toString());
    }

    /**
     * @param same 그때와 똑같이 적어 보냈는지
     */
    record AddedBefore(MyProductResponse product, boolean same) {}
}
