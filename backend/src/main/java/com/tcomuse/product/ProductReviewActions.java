package com.tcomuse.product;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
class ProductReviewActions {
    private static final int PAGE_SIZE = 20;

    record Appeal(
            String status,
            String explanation,
            int photoCount,
            Instant createdAt,
            String reviewer,
            Instant decidedAt,
            String reason) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Action(
            long id,
            String decision,
            String reviewer,
            String reason,
            Instant createdAt,
            String category,
            Appeal appeal) {}

    record Page(List<Action> items, Long nextBefore) {}

    private final JdbcClient jdbc;
    private final ProductService products;
    private final ProductImages images;
    private final TransactionTemplate transaction;

    ProductReviewActions(
            JdbcClient jdbc,
            ProductService products,
            ProductImages images,
            TransactionTemplate transaction) {
        this.jdbc = jdbc;
        this.products = products;
        this.images = images;
        this.transaction = transaction;
    }

    static final String ACTION_FIELDS =
            """
            a.id AS action_id, a.decision, u.nickname AS actor, a.category,
            a.reason AS action_reason, a.created_at AS action_at,
            h.status AS appeal_status, h.explanation, cardinality(h.photos) AS evidence_count,
            h.created_at AS appealed_at, judge.nickname AS judge, h.decided_at AS resolved_at,
            h.reason AS resolution
            """;
    static final String ACTION_JOINS =
            """
            LEFT JOIN members u ON u.id = a.reviewer_id
            LEFT JOIN product_hold_appeals h ON h.action_id = a.id
            LEFT JOIN members judge ON judge.id = h.reviewer_id
            """;

    static Action action(ResultSet r) throws SQLException {
        Long id = r.getObject("action_id", Long.class);
        if (id == null) return null;
        var resolved = r.getTimestamp("resolved_at");
        var appeal =
                r.getString("appeal_status") == null
                        ? null
                        : new Appeal(
                                r.getString("appeal_status"),
                                r.getString("explanation"),
                                r.getInt("evidence_count"),
                                r.getTimestamp("appealed_at").toInstant(),
                                r.getString("judge"),
                                resolved == null ? null : resolved.toInstant(),
                                r.getString("resolution"));
        return new Action(
                id,
                r.getString("decision"),
                r.getString("actor"),
                r.getString("action_reason"),
                r.getTimestamp("action_at").toInstant(),
                r.getString("category"),
                appeal);
    }

    Page history(long id, Long before) {
        var rows =
                jdbc.sql(
                                """
                                SELECT %s FROM product_review_actions a
                                %s
                                WHERE a.product_id = :id AND a.id < :before
                                ORDER BY a.id DESC LIMIT :size
                                """
                                        .formatted(ACTION_FIELDS, ACTION_JOINS))
                        .param("id", id)
                        .param("before", before == null ? Long.MAX_VALUE : before)
                        .param("size", PAGE_SIZE + 1)
                        .query((r, n) -> action(r))
                        .list();
        if (rows.size() <= PAGE_SIZE) return new Page(rows, null);
        return new Page(rows.subList(0, PAGE_SIZE), rows.get(PAGE_SIZE - 1).id());
    }

    void appeal(long action, long company, String explanation, List<MultipartFile> photos) {
        if (explanation.indexOf(0) >= 0) throw new BusinessException(ErrorCode.VALIDATION_ERROR);
        long product =
                jdbc.sql(
                                """
                                SELECT p.id FROM products p JOIN product_review_actions a ON a.product_id = p.id
                                WHERE a.id = :action AND a.decision = 'HOLD' AND p.company_id = :company
                                """)
                        .param("action", action)
                        .param("company", company)
                        .query(Long.class)
                        .optional()
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        // 사진을 저장하는 동안 주문과 재승인을 막지 않는다. 저장 뒤 잠금 안에서 현재 중지 건인지 다시 확인한다.
        var saved = products.saveEvidence(photos);
        AtomicBoolean committing = new AtomicBoolean();
        try {
            transaction.executeWithoutResult(tx -> {
                if (!lock(product, action)) throw stale();
                int added =
                        jdbc.sql(
                                        """
                                        INSERT INTO product_hold_appeals(action_id, explanation, photos)
                                        VALUES (:id, :text, :photos::uuid[]) ON CONFLICT (action_id) DO NOTHING
                                        """)
                                .param("id", action)
                                .param("text", explanation.strip())
                                .param(
                                        "photos",
                                        saved.stream().map(ProductFile::id).toArray(UUID[]::new))
                                .update();
                if (added == 0)
                    throw new BusinessException(ErrorCode.INVALID_STATE, "이 중지 건에는 이미 이의를 제기했어요.");
                committing.set(true);
            });
        } catch (RuntimeException e) {
            // 커밋 결과가 불명확하면 이미 접수된 증빙을 지우지 않는다.
            if (!committing.get()) images.delete(saved);
            throw e;
        }
    }

    UUID evidence(long action, int index) {
        return jdbc.sql(
                        """
                        SELECT photos[(:pos)] FROM product_hold_appeals
                        WHERE action_id = :id AND status = 'PENDING' AND :pos BETWEEN 1 AND cardinality(photos)
                        """)
                .param("id", action)
                .param("pos", index + 1)
                .query(UUID.class)
                .optional()
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    private BusinessException stale() {
        return new BusinessException(ErrorCode.INVALID_STATE, "조치나 이의제기 상태가 바뀌었습니다. 다시 확인해 주세요.");
    }

    private boolean lock(long id, long expected) {
        // 주문과 같은 상품을 먼저 잠근다. 기다리는 사이 재승인과 새 중지가 이어질 수 있다.
        boolean held =
                jdbc.sql("SELECT review_held FROM products WHERE id = :product FOR UPDATE")
                        .param("product", id)
                        .query(Boolean.class)
                        .optional()
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        long latest =
                jdbc.sql(
                                "SELECT id FROM product_review_actions WHERE product_id = :id ORDER BY id DESC LIMIT 1")
                        .param("id", id)
                        .query(Long.class)
                        .optional()
                        .orElse(0L);
        if (latest != expected) throw stale();
        return held;
    }

    @Transactional
    void change(
            long id,
            long reviewer,
            String decision,
            String category,
            String reason,
            long lastActionId) {
        boolean hold = decision.equals("HOLD");
        if (hold != (category != null))
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "판매 중지 사유 분류를 확인해 주세요.");
        if (reason.isBlank() || reason.indexOf(0) >= 0)
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "조치 사유를 적어 주세요.");
        if (lock(id, lastActionId) == hold) throw stale();

        if (!hold) {
            var pending =
                    jdbc.sql(
                                    "SELECT photos FROM product_hold_appeals WHERE action_id = :id AND status = 'PENDING'")
                            .param("id", lastActionId)
                            .query((r, n) -> List.of((UUID[]) r.getArray("photos").getArray()))
                            .optional();
            // 소명을 읽기 전 열어 둔 일반 재승인 화면이 재심사 결정을 대신할 수 없다.
            boolean reviewing = decision.equals("KEEP") || decision.equals("LIFT");
            if (reviewing != pending.isPresent()) throw stale();
            if (pending.isPresent()) {
                boolean keep = decision.equals("KEEP");
                jdbc.sql(
                                """
                                UPDATE product_hold_appeals SET status = :status, reviewer_id = :reviewer,
                                    reason = :reason, decided_at = clock_timestamp(), photos = '{}'::uuid[]
                                WHERE action_id = :id AND status = 'PENDING'
                                """)
                        .param("status", keep ? "KEPT" : "RESTORED")
                        .param("reviewer", reviewer)
                        .param("reason", reason.strip())
                        .param("id", lastActionId)
                        .update();
                TransactionSynchronizationManager.registerSynchronization(
                        new TransactionSynchronization() {
                            @Override
                            public void afterCommit() {
                                images.delete(
                                        pending.get().stream().map(ProductFile::photo).toList());
                            }
                        });
                if (keep) return;
            }
        }
        jdbc.sql("UPDATE products SET review_held = :held WHERE id = :product")
                .param("held", hold)
                .param("product", id)
                .update();
        jdbc.sql(
                        """
                        INSERT INTO product_review_actions(product_id, reviewer_id, decision, category, reason)
                        VALUES (:id, :reviewer, :decision, :category, :reason)
                        """)
                .param("id", id)
                .param("reviewer", reviewer)
                .param("decision", hold ? "HOLD" : "RESTORE")
                .param("category", category, Types.VARCHAR)
                .param("reason", reason.strip())
                .update();
    }
}
