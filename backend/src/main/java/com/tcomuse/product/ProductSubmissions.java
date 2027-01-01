package com.tcomuse.product;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.response.PageInfo;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Repository
class ProductSubmissions {
    record Receipt(
            long submissionId, String name, String status, String reason, Instant createdAt) {}

    record Pending(
            long id,
            long companyId,
            UUID requestId,
            ProductToAdd product,
            List<UUID> photos,
            boolean appeal) {}

    record Appeal(
            long originalId, String originalName, String originalReason, String explanation) {}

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
            Instant createdAt,
            @JsonInclude(JsonInclude.Include.NON_NULL) Appeal appeal) {}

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
                       SELECT a.reason FROM product_review_actions a WHERE a.product_id = s.product_id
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

    record MyReceipt(
            Long submissionId,
            @JsonInclude(JsonInclude.Include.NON_NULL) Long productId,
            String name,
            String status,
            String reason,
            Instant createdAt,
            @JsonInclude(JsonInclude.Include.NON_NULL) Long originalId,
            @JsonInclude(JsonInclude.Include.NON_NULL) String originalReason,
            @JsonInclude(JsonInclude.Include.NON_NULL) String approvalReason,
            @JsonInclude(JsonInclude.Include.NON_NULL) Long holdActionId,
            @JsonInclude(JsonInclude.Include.NON_NULL) String category,
            @JsonInclude(JsonInclude.Include.NON_NULL) String holdAppealStatus,
            @JsonInclude(JsonInclude.Include.NON_NULL) String holdAppealReason) {}

    record Receipts(List<MyReceipt> submissions, Long nextBefore) {}

    private static final int PAGE_SIZE = 20;

    Receipts mine(long company, Long before) {
        // 양수는 접수 번호, 음수는 접수 내역이 없는 기존 상품의 페이지 위치다.
        var rows =
                jdbc.sql(
                                """
                                SELECT records.*, a.id AS hold_action_id, a.category, h.status AS hold_appeal_status,
                                       h.reason AS hold_appeal_reason,
                                       CASE WHEN records.status = 'HELD' OR h.status IS NOT NULL THEN a.reason
                                            ELSE records.original_decision END AS reason
                                FROM (
                                    SELECT s.id AS submission_id, s.product_id, s.name, s.created_at,
                                           CASE WHEN p.review_held THEN 'HELD' ELSE s.status END AS status,
                                           s.reason AS original_decision, s.id AS position,
                                           s.appeal_of AS original_id, original.reason AS original_reason,
                                           s.appeal_decision_reason AS approval_reason
                                    FROM product_submissions s LEFT JOIN products p ON p.id = s.product_id
                                    LEFT JOIN product_submissions original ON original.id = s.appeal_of
                                    WHERE s.company_id = :company
                                      AND NOT EXISTS (SELECT 1 FROM product_submissions a WHERE a.appeal_of = s.id)
                                    UNION ALL
                                    SELECT NULL, p.id, p.name, p.created_at,
                                           CASE WHEN p.review_held THEN 'HELD' ELSE 'APPROVED' END,
                                           NULL, -p.id, NULL, NULL, NULL
                                    FROM products p WHERE p.company_id = :company
                                    AND NOT EXISTS (SELECT 1 FROM product_submissions WHERE product_id = p.id)
                                ) records
                                LEFT JOIN LATERAL (
                                    SELECT id, category, reason FROM product_review_actions
                                    WHERE product_id = records.product_id AND decision = 'HOLD'
                                    ORDER BY id DESC LIMIT 1
                                ) a ON true
                                LEFT JOIN product_hold_appeals h ON h.action_id = a.id
                                WHERE position < :before AND (records.status <> 'APPROVED'
                                    OR records.original_id IS NOT NULL OR h.status IS NOT NULL)
                                ORDER BY position DESC LIMIT :size
                                """)
                        .param("company", company)
                        .param("before", before == null ? Long.MAX_VALUE : before)
                        .param("size", PAGE_SIZE + 1)
                        .query(MyReceipt.class)
                        .list();
        if (rows.size() <= PAGE_SIZE) return new Receipts(rows, null);
        var last = rows.get(PAGE_SIZE - 1);
        return new Receipts(
                rows.subList(0, PAGE_SIZE),
                last.submissionId() == null ? -last.productId() : last.submissionId());
    }

    void requireRejected(long company, long id) {
        boolean eligible =
                jdbc.sql(
                                """
                                SELECT status = 'REJECTED' AND appeal_of IS NULL FROM product_submissions
                                WHERE id = :id AND company_id = :company
                                """)
                        .param("id", id)
                        .param("company", company)
                        .query(Boolean.class)
                        .optional()
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (!eligible)
            throw new BusinessException(ErrorCode.INVALID_STATE, "최초 반려 건에만 이의를 제기할 수 있습니다.");
    }

    Optional<Receipt> submit(
            long company,
            UUID request,
            ProductToAdd product,
            List<UUID> photos,
            String fingerprint,
            ProductScreening.Verdict verdict,
            ProductRequest.Appeal appeal) {
        return jdbc.sql(
                        """
                        INSERT INTO product_submissions(company_id, request_id, name, fingerprint, payload, photos, verdict, appeal_of, appeal_text)
                        VALUES (:company, :request, :name, :fingerprint, :payload::jsonb, :photos::uuid[], :verdict, :original, :explanation)
                        ON CONFLICT DO NOTHING
                        RETURNING id AS submission_id, name, status, reason, created_at
                        """)
                .param("company", company)
                .param("request", request)
                .param("name", product.name())
                .param("fingerprint", fingerprint)
                .param("payload", json.valueToTree(product).toString())
                .param("photos", photos.toArray(UUID[]::new))
                .param("verdict", verdict.name())
                .param("original", appeal == null ? null : appeal.originalId(), Types.BIGINT)
                .param(
                        "explanation",
                        appeal == null ? null : appeal.explanation().strip(),
                        Types.VARCHAR)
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

    private static final int WAITING_SIZE = 50;
    private static final String WAITING =
            """
            FROM product_submissions s JOIN members m ON m.id = s.company_id
            WHERE s.status = 'PENDING' AND s.id > :after
            """
                    + MATCH_SEARCH;

    record WaitingPage(List<Review> items, PageInfo pagination) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    WaitingPage waitingPage(String query, int requested) {
        long count =
                search("SELECT count(*) " + WAITING, query)
                        .param("after", 0L)
                        .query(Long.class)
                        .single();
        var pagination = PageInfo.of(requested, WAITING_SIZE, count);
        return new WaitingPage(waiting(query, 0, pagination.offset()), pagination);
    }

    List<Review> waiting(String query, long after) {
        return waiting(query, after, 0);
    }

    private List<Review> waiting(String query, long after, long offset) {
        return search(
                        """
                        SELECT s.*, k.name AS kind, original.name AS original_name, original.reason AS original_reason FROM (
                            SELECT s.id, s.payload, s.verdict, s.created_at, m.nickname,
                                   cardinality(s.photos) AS photo_count, s.appeal_of, s.appeal_text
                            %s
                            ORDER BY s.id LIMIT :size OFFSET :offset
                        ) s
                        LEFT JOIN product_submissions original ON original.id = s.appeal_of
                        LEFT JOIN product_kinds k ON k.id = (s.payload->>'kindId')::bigint
                        ORDER BY s.id
                        """
                                .formatted(WAITING),
                        query)
                .param("after", after)
                .param("size", WAITING_SIZE)
                .param("offset", offset)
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
                            row.getTimestamp("created_at").toInstant(),
                            row.getObject("appeal_of") == null
                                    ? null
                                    : new Appeal(
                                            row.getLong("appeal_of"),
                                            row.getString("original_name"),
                                            row.getString("original_reason"),
                                            row.getString("appeal_text")));
                })
                .list();
    }

    enum Result {
        PUBLISHED,
        AI,
        HELD,
        MANUAL,
        REJECTED
    }

    record Decision(
            Long id,
            String name,
            String seller,
            String verdict,
            Instant createdAt,
            Instant decidedAt,
            String reviewer,
            String reason,
            Long productId,
            ProductReviewActions.Action lastAction,
            @JsonInclude(JsonInclude.Include.NON_NULL) Long originalId,
            @JsonInclude(JsonInclude.Include.NON_NULL) String approvalReason) {}

    record History(
            List<Decision> items,
            Long nextBefore,
            @JsonInclude(JsonInclude.Include.NON_NULL) PageInfo pagination) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    History history(Result status, String query, Long before, Integer requested) {
        String filter =
                switch (status) {
                    case PUBLISHED -> "NOT p.review_held";
                    case AI ->
                            "s.status = 'APPROVED' AND s.reviewer_id IS NULL AND NOT p.review_held";
                    case HELD -> "p.review_held";
                    case MANUAL ->
                            "s.status = 'APPROVED' AND s.reviewer_id IS NOT NULL AND NOT p.review_held";
                    case REJECTED -> "s.status = 'REJECTED'";
                };
        boolean held = status == Result.HELD;
        boolean published = status == Result.PUBLISHED;
        boolean fromProducts = held || published;
        String cursor =
                before == null
                        ? ""
                        : held
                                ? " AND a.id < :before"
                                : published
                                        ? " AND p.id < :before"
                                        : """
                                        AND (s.decided_at, s.id) < (SELECT decided_at, id FROM product_submissions WHERE id = :before)
                                        """;
        String from =
                fromProducts
                        ? "products p LEFT JOIN product_submissions s ON s.product_id = p.id"
                        : "product_submissions s LEFT JOIN products p ON p.id = s.product_id";
        String conditions =
                """
                WHERE %s
                AND (:q = '' OR strpos(lower(coalesce(s.name, p.name)), lower(:q)) > 0
                    OR strpos(lower(m.nickname), lower(:q)) > 0
                    OR s.id::text = :number OR p.id::text = :q)
                """
                        .formatted(filter);
        String matching =
                " FROM " + from + " JOIN members m ON m.id = coalesce(s.company_id, p.company_id) ";
        // 건수에는 최근 조치와 담당자 상세가 필요 없다.
        PageInfo pagination =
                requested == null
                        ? null
                        : PageInfo.of(
                                requested,
                                PAGE_SIZE,
                                search("SELECT count(*)" + matching + conditions, query)
                                        .query(Long.class)
                                        .single());
        var statement =
                search(
                                """
                                SELECT s.id, coalesce(s.name, p.name) AS name, m.nickname AS seller, s.verdict,
                                       coalesce(s.created_at, p.created_at) AS created_at, s.decided_at,
                                       r.nickname AS reviewer, s.reason, p.id AS product_id, s.appeal_of, s.appeal_decision_reason,
                                       %s
                                %s
                                LEFT JOIN members r ON r.id = s.reviewer_id
                                LEFT JOIN LATERAL (
                                    SELECT id, reviewer_id, decision, category, reason, created_at
                                    FROM product_review_actions WHERE product_id = p.id
                                    ORDER BY id DESC LIMIT 1
                                ) a ON true
                                %s
                                %s
                                %s
                                ORDER BY %s LIMIT :size OFFSET :offset
                                """
                                        .formatted(
                                                ProductReviewActions.ACTION_FIELDS,
                                                matching,
                                                ProductReviewActions.ACTION_JOINS,
                                                conditions,
                                                cursor,
                                                held
                                                        ? "a.id DESC"
                                                        : published
                                                                ? "p.id DESC"
                                                                : "s.decided_at DESC, s.id DESC"),
                                query)
                        .param("offset", pagination == null ? 0L : pagination.offset());
        if (before != null) statement.param("before", before);
        var rows =
                statement
                        .param("size", PAGE_SIZE + 1)
                        .query((r, n) -> {
                            var last = ProductReviewActions.action(r);
                            return new Decision(
                                    r.getObject("id", Long.class),
                                    r.getString("name"),
                                    r.getString("seller"),
                                    r.getString("verdict"),
                                    r.getTimestamp("created_at").toInstant(),
                                    r.getTimestamp("decided_at") == null
                                            ? null
                                            : r.getTimestamp("decided_at").toInstant(),
                                    r.getString("reviewer"),
                                    r.getString("reason"),
                                    r.getObject("product_id", Long.class),
                                    last,
                                    r.getObject("appeal_of", Long.class),
                                    r.getString("appeal_decision_reason"));
                        })
                        .list();
        if (rows.size() <= PAGE_SIZE) return new History(rows, null, pagination);
        var end = rows.get(PAGE_SIZE - 1);
        return new History(
                rows.subList(0, PAGE_SIZE),
                held ? end.lastAction().id() : published ? end.productId() : end.id(),
                pagination);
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
                        SELECT id, company_id, request_id, payload, photos, status, appeal_of FROM product_submissions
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
                            List.of((UUID[]) row.getArray("photos").getArray()),
                            row.getObject("appeal_of") != null);
                })
                .optional()
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    void finish(long id, Long reviewer, Long product, String reason) {
        jdbc.sql(
                        """
                        UPDATE product_submissions SET status = :status, reviewer_id = :reviewer, product_id = :product,
                            reason = :reason, appeal_decision_reason = :approval, payload = NULL, photos = NULL, decided_at = now()
                        WHERE id = :id AND status = 'PENDING'
                        """)
                .param("status", product == null ? "REJECTED" : "APPROVED")
                .param("reviewer", reviewer, Types.BIGINT)
                .param("product", product, Types.BIGINT)
                .param("reason", product == null ? reason : null, Types.VARCHAR)
                .param("approval", product == null ? null : reason, Types.VARCHAR)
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

    long productForAction(long id) {
        var result =
                jdbc.sql("SELECT coalesce(product_id, 0) FROM product_submissions WHERE id = :id")
                        .param("id", id)
                        .query(Long.class)
                        .optional()
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (result == 0)
            throw new BusinessException(ErrorCode.INVALID_STATE, "승인된 상품만 처리할 수 있습니다.");
        return result;
    }

    long approvedProduct(long submissionId) {
        return jdbc.sql(
                        "SELECT product_id FROM product_submissions WHERE id = :id AND status = 'APPROVED'")
                .param("id", submissionId)
                .query(Long.class)
                .optional()
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    UUID approvedPhoto(long id, int index) {
        String prefix = "/api/products/images/";
        return jdbc.sql(
                        """
                        SELECT (ARRAY[p.image_url] || p.extra_image_urls)[(:pos)]
                        FROM products p WHERE p.id = :id
                          AND :pos BETWEEN 1 AND 1 + cardinality(p.extra_image_urls)
                        """)
                .param("pos", index + 1)
                .param("id", id)
                .query(String.class)
                .optional()
                .map(ProductFile::photoPath)
                .filter(url -> url.startsWith(prefix))
                .map(url -> UUID.fromString(url.substring(prefix.length())))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    boolean published(UUID photo) {
        return jdbc.sql(
                        """
                        SELECT EXISTS(SELECT 1 FROM published_products WHERE image_url IN (:url, :withModel) OR extra_image_urls @> ARRAY[:url]::text[])
                        """)
                .param("url", ProductFile.photo(photo).photoUrl(false))
                .param("withModel", ProductFile.photo(photo).photoUrl(true))
                .query(Boolean.class)
                .single();
    }
}
