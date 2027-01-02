package com.tcomuse.inquiry;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class OfficialQaStore {
    public record Qa(long id, String question, String answer, Instant updatedAt, long revision) {}

    private final JdbcClient jdbc;

    OfficialQaStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Qa> list(long product) {
        return jdbc.sql(
                        """
                        SELECT q.id,q.question,q.answer,q.updated_at,q.revision
                        FROM product_qas q JOIN published_products p ON p.id=q.product_id
                        WHERE p.id=:product ORDER BY q.updated_at DESC,q.id DESC
                        """)
                .param("product", product)
                .query(Qa.class)
                .list();
    }

    /** 오래된 동일 질문은 먼저 남기고 나머지는 최근에 확인한 문답으로 입력 범위를 제한한다. */
    public List<Qa> candidates(long product, String question, int limit) {
        return jdbc.sql(
                        """
                        SELECT q.id,q.question,q.answer,q.updated_at,q.revision
                        FROM product_qas q JOIN published_products p ON p.id=q.product_id
                        WHERE p.id=:product
                        ORDER BY (lower(regexp_replace(q.question,'[[:space:][:punct:]]','','g'))
                            = lower(regexp_replace(:question,'[[:space:][:punct:]]','','g'))) DESC,
                            q.updated_at DESC,q.id DESC LIMIT :bound
                        """)
                .param("product", product)
                .param("question", question)
                .param("bound", limit)
                .query(Qa.class)
                .list();
    }

    public boolean stillPublished(long product, List<Qa> used) {
        if (used.isEmpty()) return true;
        return jdbc.sql(
                        """
                        SELECT q.id,q.question,q.answer,q.updated_at,q.revision
                        FROM product_qas q JOIN published_products p ON p.id=q.product_id
                        WHERE p.id=:product AND q.id IN (:ids)
                        """)
                .param("product", product)
                .param("ids", used.stream().map(Qa::id).toList())
                .query(Qa.class)
                .list()
                .containsAll(used);
    }

    Optional<Long> answeredProduct(long company, long inquiry) {
        return jdbc.sql(
                        """
                        SELECT p.id FROM product_inquiries i JOIN products p ON p.id=i.product_id
                        WHERE i.id=:inquiry AND i.answer IS NOT NULL AND p.company_id=:company AND NOT p.review_held
                        FOR SHARE OF i,p
                        """)
                .param("inquiry", inquiry)
                .param("company", company)
                .query(Long.class)
                .optional();
    }

    Optional<Long> lockRevision(long company, long product, long id) {
        return jdbc.sql(
                        """
                        SELECT q.revision FROM product_qas q JOIN products p ON p.id=q.product_id
                        WHERE q.id=:id AND p.id=:product AND p.company_id=:company FOR UPDATE OF q
                        """)
                .param("company", company)
                .param("product", product)
                .param("id", id)
                .query(Long.class)
                .optional();
    }

    /** 문의를 지운 뒤까지 원문을 추적하지 않는다. 공개 여부와 문안은 판매자가 최종 확인한다. */
    boolean copiesPrivateText(long product, String question, String answer) {
        return jdbc.sql(
                        """
                        SELECT EXISTS(
                            SELECT 1 FROM product_inquiries i
                            CROSS JOIN LATERAL (VALUES (i.question),(i.answer)) AS original(line)
                            CROSS JOIN (VALUES (:question),(:answer)) AS draft(line)
                            CROSS JOIN LATERAL (
                                SELECT lower(regexp_replace(original.line,'[[:space:][:punct:]]','','g')) AS src,
                                       lower(regexp_replace(draft.line,'[[:space:][:punct:]]','','g')) AS dst
                            ) AS normalized
                            WHERE i.product_id=:product AND NOT i.is_public
                              AND (src=dst OR (length(src)>=8 AND strpos(dst,src)>0))
                        )
                        """)
                .param("product", product)
                .param("question", question)
                .param("answer", answer)
                .query(Boolean.class)
                .single();
    }

    Qa add(long product, String question, String answer) {
        return jdbc.sql(
                        """
                        INSERT INTO product_qas(product_id,question,answer) VALUES (:product,:question,:answer)
                        RETURNING id,question,answer,updated_at,revision
                        """)
                .param("product", product)
                .param("question", question)
                .param("answer", answer)
                .query(Qa.class)
                .single();
    }

    Qa edit(long id, String question, String answer) {
        return jdbc.sql(
                        """
                        UPDATE product_qas SET question=:question,answer=:answer,updated_at=now(),revision=revision+1
                        WHERE id=:id RETURNING id,question,answer,updated_at,revision
                        """)
                .param("id", id)
                .param("question", question)
                .param("answer", answer)
                .query(Qa.class)
                .single();
    }

    void delete(long id) {
        jdbc.sql("DELETE FROM product_qas WHERE id=:id").param("id", id).update();
    }
}
