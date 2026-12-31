package com.tcomuse.product;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class ProductSubmissions {
    record Receipt(
            long submissionId, String name, String status, String reason, Instant createdAt) {}

    record Pending(
            long id, long companyId, UUID requestId, ProductToAdd product, List<UUID> photos) {}

    record Review(
            long id,
            String name,
            String seller,
            String kind,
            int price,
            String description,
            List<String> tags,
            List<ProductOption> options,
            ProductFacts facts,
            int photoCount,
            String verdict,
            Instant createdAt) {}

    private final JdbcClient jdbc;
    private final ObjectMapper json;
    private final ProductForms forms;

    ProductSubmissions(JdbcClient jdbc, ObjectMapper json, ProductForms forms) {
        this.jdbc = jdbc;
        this.json = json;
        this.forms = forms;
    }

    String kind(Long id) {
        return id == null
                ? null
                : jdbc.sql("SELECT name FROM product_kinds WHERE id = :id")
                        .param("id", id)
                        .query(String.class)
                        .single();
    }

    Optional<Receipt> find(long company, UUID request, String fingerprint) {
        return jdbc.sql(
                        """
                        SELECT id, name, status, reason, created_at, fingerprint FROM product_submissions
                        WHERE company_id = :company AND request_id = :request
                        """)
                .param("company", company)
                .param("request", request)
                .query((row, n) -> {
                    if (!fingerprint.equals(row.getString("fingerprint")))
                        throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
                    return new Receipt(
                            row.getLong("id"),
                            row.getString("name"),
                            row.getString("status"),
                            row.getString("reason"),
                            row.getTimestamp("created_at").toInstant());
                })
                .optional();
    }

    record Receipts(List<Receipt> submissions, Long nextBefore) {}

    private static final int PAGE_SIZE = 20;

    Receipts mine(long company, Long before) {
        List<Receipt> rows =
                jdbc.sql(
                                """
                                SELECT id AS submission_id, name, status, reason, created_at FROM product_submissions
                                WHERE company_id = :company AND status <> 'APPROVED' AND id < :before
                                ORDER BY id DESC LIMIT :size
                                """)
                        .param("company", company)
                        .param("before", before == null ? Long.MAX_VALUE : before)
                        .param("size", PAGE_SIZE + 1)
                        .query(Receipt.class)
                        .list();
        if (rows.size() <= PAGE_SIZE) return new Receipts(rows, null);
        return new Receipts(rows.subList(0, PAGE_SIZE), rows.get(PAGE_SIZE - 1).submissionId());
    }

    Optional<Receipt> submit(
            long company,
            UUID request,
            ProductToAdd product,
            List<UUID> photos,
            String fingerprint,
            ProductScreening.Verdict verdict) {
        return jdbc.sql(
                        """
                        INSERT INTO product_submissions(company_id, request_id, name, fingerprint, payload, photos, verdict)
                        VALUES (:company, :request, :name, :fingerprint, :payload::jsonb, :photos::uuid[], :verdict)
                        ON CONFLICT (company_id, request_id) DO NOTHING
                        RETURNING id AS submission_id, name, status, reason, created_at
                        """)
                .param("company", company)
                .param("request", request)
                .param("name", product.name())
                .param("fingerprint", fingerprint)
                .param("payload", json.valueToTree(product).toString())
                .param("photos", photos.toArray(UUID[]::new))
                .param("verdict", verdict.name())
                .query(Receipt.class)
                .optional();
    }

    List<Review> waiting() {
        return jdbc.sql(
                        """
                        SELECT s.id, s.payload, s.verdict, s.created_at, m.nickname, k.name AS kind,
                               cardinality(s.photos) AS photo_count
                        FROM product_submissions s JOIN members m ON m.id = s.company_id
                        LEFT JOIN product_kinds k ON k.id = (s.payload->>'kindId')::bigint
                        WHERE s.status = 'PENDING' ORDER BY s.id LIMIT 50
                        """)
                .query((row, n) -> {
                    var p = parse(row.getString("payload"));
                    String kind = row.getString("kind");
                    return new Review(
                            row.getLong("id"),
                            p.name(),
                            row.getString("nickname"),
                            kind,
                            p.price(),
                            p.description(),
                            p.tags(),
                            p.options(),
                            forms.readWithKind(kind, p.details().answers(), p.options()),
                            row.getInt("photo_count"),
                            row.getString("verdict"),
                            row.getTimestamp("created_at").toInstant());
                })
                .list();
    }

    private ProductToAdd parse(String payload) {
        try {
            return json.readValue(payload, ProductToAdd.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("검수 중인 상품을 읽을 수 없습니다.");
        }
    }

    Pending lock(long id) {
        return jdbc.sql(
                        """
                        SELECT id, company_id, request_id, payload, photos, status FROM product_submissions
                        WHERE id = :id FOR UPDATE
                        """)
                .param("id", id)
                .query((row, n) -> {
                    if (!row.getString("status").equals("PENDING"))
                        throw new BusinessException(ErrorCode.INVALID_STATE, "이미 처리한 상품입니다.");
                    return new Pending(
                            id,
                            row.getLong("company_id"),
                            row.getObject("request_id", UUID.class),
                            parse(row.getString("payload")),
                            List.of((UUID[]) row.getArray("photos").getArray()));
                })
                .optional()
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    void finish(long id, Long reviewer, Long product, String reason) {
        jdbc.sql(
                        """
                        UPDATE product_submissions SET status = :status, reviewer_id = :reviewer, product_id = :product,
                            reason = :reason, payload = NULL, photos = NULL, decided_at = now()
                        WHERE id = :id AND status = 'PENDING'
                        """)
                .param("status", product == null ? "REJECTED" : "APPROVED")
                .param("reviewer", reviewer, Types.BIGINT)
                .param("product", product, Types.BIGINT)
                .param("reason", reason, Types.VARCHAR)
                .param("id", id)
                .update();
    }

    UUID photo(long id, int index) {
        return jdbc.sql(
                        """
                        SELECT photos[(:pos)] FROM product_submissions
                        WHERE id = :id AND status = 'PENDING' AND :pos BETWEEN 1 AND cardinality(photos)
                        """)
                .param("pos", index + 1)
                .param("id", id)
                .query(UUID.class)
                .optional()
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    boolean published(UUID photo) {
        return jdbc.sql(
                        """
                        SELECT EXISTS(SELECT 1 FROM products WHERE image_url IN (:url, :withModel) OR extra_image_urls @> ARRAY[:url]::text[])
                        """)
                .param("url", ProductFile.photo(photo).photoUrl(false))
                .param("withModel", ProductFile.photo(photo).photoUrl(true))
                .query(Boolean.class)
                .single();
    }
}
