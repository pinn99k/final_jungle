package com.tcomuse.product;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 자동 승인 이후 조치. 원래 판정과 상품, 주문을 변경 이력으로 덮어쓰지 않는다. */
@Service
class ProductReviewActions {
    private static final int PAGE_SIZE = 20;

    record Action(long id, String decision, String reviewer, String reason, Instant createdAt) {}

    record Page(List<Action> items, Long nextBefore) {}

    private record Submission(Long productId, boolean automatic) {}

    private final JdbcClient jdbc;

    ProductReviewActions(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Page history(long id, Long before) {
        var rows =
                jdbc.sql(
                                """
                                SELECT a.id, a.decision, m.nickname AS reviewer, a.reason, a.created_at
                                FROM product_review_actions a JOIN members m ON m.id = a.reviewer_id
                                WHERE a.submission_id = :id AND a.id < :before
                                ORDER BY a.id DESC LIMIT :size
                                """)
                        .param("id", id)
                        .param("before", before == null ? Long.MAX_VALUE : before)
                        .param("size", PAGE_SIZE + 1)
                        .query(Action.class)
                        .list();
        if (rows.size() <= PAGE_SIZE) return new Page(rows, null);
        return new Page(rows.subList(0, PAGE_SIZE), rows.get(PAGE_SIZE - 1).id());
    }

    @Transactional
    void change(long id, long reviewer, boolean hold, String reason, long lastActionId) {
        if (reason.isBlank() || reason.indexOf(0) >= 0)
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "조치 사유를 적어 주세요.");
        var submission =
                jdbc.sql(
                                """
                                SELECT product_id, status = 'APPROVED' AND reviewer_id IS NULL AND verdict = 'MATCH' AS automatic
                                FROM product_submissions WHERE id = :id
                                """)
                        .param("id", id)
                        .query(Submission.class)
                        .optional()
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (!submission.automatic())
            throw new BusinessException(ErrorCode.INVALID_STATE, "AI가 승인한 상품만 처리할 수 있습니다.");

        // 주문이 이 상품을 먼저 읽었다면 재고가 확정될 때까지 기다린다.
        boolean held =
                jdbc.sql("SELECT review_held FROM products WHERE id = :product FOR UPDATE")
                        .param("product", submission.productId())
                        .query(Boolean.class)
                        .single();
        // 잠금을 기다리는 사이 중지 후 재승인까지 끝나면 상태만으로는 오래된 요청을 거를 수 없다.
        long latest =
                jdbc.sql(
                                "SELECT id FROM product_review_actions WHERE submission_id = :id ORDER BY id DESC LIMIT 1")
                        .param("id", id)
                        .query(Long.class)
                        .optional()
                        .orElse(0L);
        if (held == hold || latest != lastActionId)
            throw new BusinessException(ErrorCode.INVALID_STATE, "다른 운영자가 먼저 처리했습니다. 다시 확인해 주세요.");

        jdbc.sql("UPDATE products SET review_held = :held WHERE id = :product")
                .param("held", hold)
                .param("product", submission.productId())
                .update();
        jdbc.sql(
                        """
                        INSERT INTO product_review_actions(submission_id, reviewer_id, decision, reason)
                        VALUES (:id, :reviewer, :decision, :reason)
                        """)
                .param("id", id)
                .param("reviewer", reviewer)
                .param("decision", hold ? "HOLD" : "RESTORE")
                .param("reason", reason.strip())
                .update();
    }
}
