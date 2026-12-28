package com.tcomuse.product;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Types;
import java.util.List;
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
                        FROM products p
                        WHERE p.company_id = :company
                        ORDER BY p.id DESC
                        """)
                .param("company", companyId)
                .query(MyProductResponse.class)
                .list();
    }

    /**
     * 상품과, 재고를 담는 옵션(docs/adr.md #142)을 함께 넣는다.
     *
     * @param colors 옵션에 적은 색을 손님이 찾는 말로 바꾼 것
     */
    @Transactional
    MyProductResponse add(
            long companyId,
            ProductRequest product,
            ProductDetails details,
            List<String> colors,
            List<String> tags,
            List<String> imageUrls) {
        String name = product.name().strip();
        String imageUrl = imageUrls.getFirst();
        long id =
                jdbc.sql(
                                """
                                INSERT INTO products
                                    (company_id, name, image_url, extra_image_urls, price, description,
                                     material, care, size_guide, details, kind_id, colors, tags, created_at)
                                VALUES
                                    (:company, :name, :imageUrl, :extraImageUrls, :price, :description,
                                     :material, :care, :sizeGuide, :details::jsonb, :kind, :colors, :tags, now())
                                RETURNING id
                                """)
                        .param("company", companyId)
                        .param("name", name)
                        .param("imageUrl", imageUrl)
                        .param("extraImageUrls", imageUrls.stream().skip(1).toArray(String[]::new))
                        .param("price", product.price())
                        .param("description", blankToNull(product.description()))
                        .param("material", details.material())
                        .param("care", details.care())
                        .param("sizeGuide", details.sizeGuide())
                        .param("details", json.valueToTree(details.others()).toString())
                        .param("kind", product.kindId(), Types.BIGINT)
                        .param("colors", colors.toArray(String[]::new))
                        .param("tags", tags.toArray(String[]::new))
                        .query(Long.class)
                        .single();
        List<ProductOption> options = product.options();
        // 번호가 적은 순서대로 붙어, 손님에게도 그 순서로 보인다.
        jdbc.sql(
                        """
                        INSERT INTO product_options (product_id, color, size, stock)
                        SELECT :product, color, size, stock
                        FROM unnest(:colors::text[], :sizes::text[], :stocks::int[])
                            WITH ORDINALITY AS written (color, size, stock, place)
                        ORDER BY place
                        """)
                .param("product", id)
                .param("colors", options.stream().map(ProductOption::color).toArray(String[]::new))
                .param("sizes", options.stream().map(ProductOption::size).toArray(String[]::new))
                .param("stocks", options.stream().map(ProductOption::stock).toArray(Integer[]::new))
                .update();
        int stock = options.stream().mapToInt(ProductOption::stock).sum();
        return new MyProductResponse(id, name, imageUrl, product.price(), stock);
    }

    // 적지 않은 것은 비워 둔다. AI가 빈 글을 근거로 쓰지 않는다.
    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }
}
