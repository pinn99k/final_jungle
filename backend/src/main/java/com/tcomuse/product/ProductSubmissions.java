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

    // 재전송과 내 상품에서 동일하게 현재 공개 상태와 판매자에게 보낼 사유를 읽는다.
    private static final String RECEIPT =
            """
            SELECT s.id AS submission_id, s.name, s.created_at, s.fingerprint,
                   CASE WHEN p.review_held THEN 'HELD' ELSE s.status END AS status,
                   CASE WHEN p.review_held THEN (
                       SELECT a.reason FROM product_review_actions a WHERE a.submission_id = s.id
                       ORDER BY a.id DESC LIMIT 1
                   ) ELSE s.reason END AS reason
            FROM product_submissions s LEFT JOIN products p ON p.id = s.product_id
            WHERE s.company_id = :company
            """;

    Optional<Receipt> find(long company, UUID request, String fingerprint) {
        return jdbc.sql(RECEIPT + " AND s.request_id = :request")
                .param("company", company)
                .param("request", request)
                .query((row, n) -> {
                    if (!fingerprint.equals(row.getString("fingerprint")))
                        throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
                    return new Receipt(
                            row.getLong("submission_id"),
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
                                RECEIPT
                                        + """
                                        AND (s.status <> 'APPROVED' OR p.review_held) AND s.id < :before
                                        ORDER BY s.id DESC LIMIT :size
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

    private static final String MATCH_SEARCH =
            """
            AND (:q = '' OR strpos(lower(s.name), lower(:q)) > 0
                OR strpos(lower(m.nickname), lower(:q)) > 0
                OR s.id::text = :number OR s.product_id::text = :q)
            """;

    private JdbcClient.StatementSpec search(String sql, String query) {
        String q = query.strip();
        if (q.length() > 100 || q.indexOf(0) >= 0)
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "검색어를 100자 이내로 적어 주세요.");
        return jdbc.sql(sql).param("q", q).param("number", q.startsWith("#") ? q.substring(1) : q);
    }

    List<Review> waiting(String query, long after) {
        return search(
                        """
                        SELECT s.id, s.payload, s.verdict, s.created_at, m.nickname, k.name AS kind,
                               cardinality(s.photos) AS photo_count
                        FROM product_submissions s JOIN members m ON m.id = s.company_id
                        LEFT JOIN product_kinds k ON k.id = (s.payload->>'kindId')::bigint
                        WHERE s.status = 'PENDING' AND s.id > :after
                        """
                                + MATCH_SEARCH
                                + " ORDER BY s.id LIMIT 50",
                        query)
                .param("after", after)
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

    enum Result {
        AI,
        HELD,
        MANUAL,
        REJECTED
    }

    record Decision(
            long id,
            String name,
            String seller,
            String verdict,
            Instant createdAt,
            Instant decidedAt,
            String reviewer,
            String reason,
            Long productId,
            ProductReviewActions.Action lastAction) {}

    record History(List<Decision> items, Long nextBefore) {}

    History history(Result status, String query, Long before) {
        String filter =
                switch (status) {
                    case AI ->
                            "s.status = 'APPROVED' AND s.reviewer_id IS NULL AND NOT p.review_held";
                    case HELD -> "p.review_held";
                    case MANUAL -> "s.status = 'APPROVED' AND s.reviewer_id IS NOT NULL";
                    case REJECTED -> "s.status = 'REJECTED'";
                };
        boolean held = status == Result.HELD;
        String cursor =
                before == null
                        ? ""
                        : held
                                ? " AND a.id < :before"
                                : """
                                AND (s.decided_at, s.id) < (SELECT decided_at, id FROM product_submissions WHERE id = :before)
                                """;
        var statement =
                search(
                        """
                        SELECT s.id, s.name, m.nickname AS seller, s.verdict, s.created_at, s.decided_at,
                               r.nickname AS reviewer, s.reason, s.product_id,
                               a.id AS action_id, a.decision, u.nickname AS actor,
                               a.reason AS action_reason, a.created_at AS action_at
                        FROM product_submissions s
                        JOIN members m ON m.id = s.company_id
                        LEFT JOIN members r ON r.id = s.reviewer_id
                        LEFT JOIN products p ON p.id = s.product_id
                        LEFT JOIN LATERAL (
                            SELECT id, reviewer_id, decision, reason, created_at
                            FROM product_review_actions WHERE submission_id = s.id
                            ORDER BY id DESC LIMIT 1
                        ) a ON true
                        LEFT JOIN members u ON u.id = a.reviewer_id
                        WHERE %s
                        %s
                        %s
                        ORDER BY %s LIMIT :size
                        """
                                .formatted(
                                        filter,
                                        MATCH_SEARCH,
                                        cursor,
                                        held ? "a.id DESC" : "s.decided_at DESC, s.id DESC"),
                        query);
        if (before != null) statement.param("before", before);
        var rows =
                statement
                        .param("size", PAGE_SIZE + 1)
                        .query((r, n) -> {
                            Long actionId = r.getObject("action_id", Long.class);
                            var last =
                                    actionId == null
                                            ? null
                                            : new ProductReviewActions.Action(
                                                    actionId,
                                                    r.getString("decision"),
                                                    r.getString("actor"),
                                                    r.getString("action_reason"),
                                                    r.getTimestamp("action_at").toInstant());
                            return new Decision(
                                    r.getLong("id"),
                                    r.getString("name"),
                                    r.getString("seller"),
                                    r.getString("verdict"),
                                    r.getTimestamp("created_at").toInstant(),
                                    r.getTimestamp("decided_at").toInstant(),
                                    r.getString("reviewer"),
                                    r.getString("reason"),
                                    r.getObject("product_id", Long.class),
                                    last);
                        })
                        .list();
        if (rows.size() <= PAGE_SIZE) return new History(rows, null);
        var end = rows.get(PAGE_SIZE - 1);
        return new History(rows.subList(0, PAGE_SIZE), held ? end.lastAction().id() : end.id());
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

    UUID approvedPhoto(long id, int index) {
        String prefix = "/api/products/images/";
        return jdbc.sql(
                        """
                        SELECT (ARRAY[p.image_url] || p.extra_image_urls)[(:pos)]
                        FROM product_submissions s JOIN products p ON p.id = s.product_id
                        WHERE s.id = :id AND s.status = 'APPROVED'
                          AND :pos BETWEEN 1 AND 1 + cardinality(p.extra_image_urls)
                        """)
                .param("pos", index + 1)
                .param("id", id)
                .query(String.class)
                .optional()
                .filter(url -> url.startsWith(prefix))
                .map(url -> UUID.fromString(url.substring(prefix.length())))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    boolean published(UUID photo) {
        return jdbc.sql(
                        """
                        SELECT EXISTS(SELECT 1 FROM published_products WHERE image_url = :url OR extra_image_urls @> ARRAY[:url]::text[])
                        """)
                .param("url", "/api/products/images/" + photo)
                .query(Boolean.class)
                .single();
    }
}
