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

    /** 상품과, 재고를 담는 '기본' 옵션(docs/adr.md #142)을 함께 넣는다. */
    @Transactional
    MyProductResponse add(
            long companyId,
            ProductRequest product,
            ProductDetails details,
            List<String> tags,
            List<String> imageUrls) {
        String name = product.name().strip();
        String imageUrl = imageUrls.getFirst();
        long id =
                jdbc.sql(
                                """
                                INSERT INTO products
                                    (company_id, name, image_url, extra_image_urls, price, description,
                                     material, care, size_guide, details, kind_id, color, tags, created_at)
                                VALUES
                                    (:company, :name, :imageUrl, :extraImageUrls, :price, :description,
                                     :material, :care, :sizeGuide, :details::jsonb, :kind, :color, :tags, now())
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
                        .param("color", details.color())
                        .param("tags", tags.toArray(String[]::new))
                        .query(Long.class)
                        .single();
        jdbc.sql("INSERT INTO product_options (product_id, stock) VALUES (:product, :stock)")
                .param("product", id)
                .param("stock", product.stock())
                .update();
        return new MyProductResponse(id, name, imageUrl, product.price(), product.stock());
    }

    // 적지 않은 것은 비워 둔다. AI가 빈 글을 근거로 쓰지 않는다.
    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }
}
