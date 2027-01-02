package com.tcomuse.product;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 기업이 한 번 답한 질문을 모아 둔다(R-408). 상품이 {@code null}이면 그 기업의 모든 상품에 같은 것이다. */
@Repository
public class ProductFaqStore {

    public record Faq(Long productId, String question, String answer, Instant updatedAt) {}

    private final JdbcClient jdbc;

    ProductFaqStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 이 상품들을 팔 때 쓸 답. 먼저 적은 것부터 준다. */
    public List<Faq> find(long companyId, List<Long> productIds) {
        return jdbc.sql(
                        """
                        SELECT product_id, question, answer, updated_at FROM product_faqs
                        WHERE company_id = :company
                          AND (product_id IS NULL OR product_id IN (:products))
                        ORDER BY id
                        """)
                .param("company", companyId)
                .param("products", productIds)
                .query((row, number) ->
                        new Faq(
                                row.getObject("product_id", Long.class),
                                row.getString("question"),
                                row.getString("answer"),
                                row.getTimestamp("updated_at").toInstant()))
                .list();
    }

    /** 같은 질문의 답이 있으면 바꾼다. */
    public void write(long companyId, Long productId, String question, String answer, Instant now) {
        jdbc.sql(
                        """
                        INSERT INTO product_faqs
                            (company_id, product_id, question, answer, created_at, updated_at)
                        VALUES (:company, :product, :question, :answer, :now, :now)
                        ON CONFLICT (company_id, product_id, question)
                        DO UPDATE SET answer = EXCLUDED.answer, updated_at = EXCLUDED.updated_at
                        """)
                .param("company", companyId)
                .param("product", productId, Types.BIGINT)
                .param("question", question)
                .param("answer", answer)
                .param("now", Timestamp.from(now))
                .update();
    }

    /** 화면에 보인 그 답만 지운다. 그사이 다른 방송에서 고쳤으면 새 답을 남긴다. */
    public void remove(long companyId, Long productId, String question, Instant savedAt) {
        jdbc.sql(
                        """
                        DELETE FROM product_faqs
                        WHERE company_id = :company AND question = :question
                          AND product_id IS NOT DISTINCT FROM :product
                          AND updated_at <= :savedAt
                        """)
                .param("company", companyId)
                .param("product", productId, Types.BIGINT)
                .param("question", question)
                .param("savedAt", Timestamp.from(savedAt))
                .update();
    }
}
