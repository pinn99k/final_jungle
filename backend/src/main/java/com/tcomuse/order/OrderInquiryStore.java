package com.tcomuse.order;

import com.tcomuse.auth.Role;
import java.sql.Types;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class OrderInquiryStore {
    private final JdbcClient jdbc;

    OrderInquiryStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // 취소한 품목도 문의할 수 있다. 같은 주문 안의 다른 기업에는 대화를 열지 않는다.
    private static final String PAID =
            """
            JOIN payments pay ON pay.order_id = o.id AND pay.status = 'PAID'
            JOIN members buyer ON buyer.id = o.buyer_id AND buyer.expires_at IS NULL AND buyer.withdrawn_at IS NULL
            JOIN members seller ON seller.id = :company AND seller.role = 'COMPANY' AND seller.withdrawn_at IS NULL
            JOIN LATERAL (
                SELECT i.product_name FROM order_items i
                JOIN product_options opt ON opt.id = i.option_id
                JOIN products p ON p.id = opt.product_id
                WHERE i.order_id = o.id AND p.company_id = :company
                ORDER BY i.id LIMIT 1
            ) item ON true
            WHERE o.status = 'PAID'
            """;

    boolean allowed(long orderId, long companyId, Long buyerId, boolean write) {
        // 구매자가 탈퇴하며 대화를 지우는 중이면 답변도 기다렸다가 권한을 다시 확인한다.
        return jdbc.sql(
                        "SELECT o.id FROM orders o "
                                + PAID
                                + " AND o.id = :order AND (:buyer IS NULL OR o.buyer_id = :buyer)"
                                + (write ? " FOR SHARE OF buyer, seller FOR UPDATE OF o" : ""))
                .param("company", companyId)
                .param("order", orderId)
                .param("buyer", buyerId, Types.BIGINT)
                .query(Long.class)
                .optional()
                .isPresent();
    }

    record Summary(
            long orderId, String productName, long lastId, Instant updatedAt, Instant answeredAt) {}

    List<Summary> list(long companyId, long before, int limit) {
        return jdbc.sql(
                        """
                        SELECT recent.order_id,item.product_name,recent.last_id,recent.updated_at,recent.answered_at
                        FROM (
                            SELECT DISTINCT ON (q.order_id) q.order_id, q.answered_at, m.id AS last_id, m.created_at AS updated_at
                            FROM order_inquiries q
                            JOIN LATERAL (
                                SELECT id,created_at FROM order_inquiry_messages
                                WHERE inquiry_id = q.id ORDER BY id DESC LIMIT 1
                            ) m ON true
                            WHERE q.company_id = :company
                            ORDER BY q.order_id, q.id DESC
                        ) recent JOIN orders o ON o.id = recent.order_id
                        """
                                + PAID
                                + " AND recent.last_id < :before ORDER BY recent.last_id DESC LIMIT :limit")
                .param("company", companyId)
                .param("before", before)
                .param("limit", limit)
                .query(Summary.class)
                .list();
    }

    List<OrderInquiryService.Message> messages(long orderId, long companyId) {
        return jdbc.sql(
                        """
                        SELECT m.id,m.inquiry_id,m.author,m.body,m.created_at
                        FROM order_inquiries q JOIN order_inquiry_messages m ON m.inquiry_id=q.id
                        WHERE q.order_id=:order AND q.company_id=:company ORDER BY m.id
                        """)
                .param("order", orderId)
                .param("company", companyId)
                .query(OrderInquiryService.Message.class)
                .list();
    }

    record Latest(long inquiryId, long lastId, Instant answeredAt) {}

    Latest latest(long orderId, long companyId) {
        return jdbc.sql(
                        """
                        SELECT q.id AS inquiry_id,m.id AS last_id,q.answered_at
                        FROM order_inquiries q JOIN order_inquiry_messages m ON m.inquiry_id=q.id
                        WHERE q.order_id=:order AND q.company_id=:company ORDER BY q.id DESC,m.id DESC LIMIT 1
                        """)
                .param("order", orderId)
                .param("company", companyId)
                .query(Latest.class)
                .optional()
                .orElse(null);
    }

    long open(long orderId, long companyId) {
        return jdbc.sql(
                        "INSERT INTO order_inquiries(order_id,company_id) VALUES (:order,:company) RETURNING id")
                .param("order", orderId)
                .param("company", companyId)
                .query(Long.class)
                .single();
    }

    void append(long id, Role author, String body, Instant now) {
        var at = now.atOffset(ZoneOffset.UTC);
        jdbc.sql(
                        """
                        INSERT INTO order_inquiry_messages(inquiry_id,author,body,created_at)
                        VALUES (:id,:author,:body,:now)
                        """)
                .param("id", id)
                .param("author", author.name())
                .param("body", body)
                .param("now", at)
                .update();
        jdbc.sql("UPDATE order_inquiries SET answered_at=:at WHERE id=:id")
                .param("id", id)
                .param("at", author == Role.COMPANY ? at : null, Types.TIMESTAMP_WITH_TIMEZONE)
                .update();
    }
}
