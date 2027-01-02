package com.tcomuse.inquiry;

import com.tcomuse.auth.ActiveMembers;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.inquiry.InquiryController.Question;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class InquiryStore {
    private static final int SIZE = 30;
    private final JdbcClient jdbc;

    InquiryStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    sealed interface Item permits Entry, Hidden {}

    record Hidden(boolean hidden) implements Item {}

    record Entry(
            long id,
            long productId,
            String productName,
            Long optionId,
            String color,
            String size,
            boolean isPublic,
            String question,
            Instant createdAt,
            String answer,
            Instant answeredAt,
            boolean hidden,
            String source,
            Long broadcastId)
            implements Item {}

    record Page(List<Item> items, Long nextCursor) {}

    record Saved(
            long id,
            long productId,
            Long optionId,
            boolean isPublic,
            String question,
            String source,
            Long broadcastId) {}

    record Target(
            long id,
            long memberId,
            long productId,
            Long optionId,
            boolean isPublic,
            Long broadcastId,
            String question) {}

    private static final String ROWS =
            """
            SELECT i.id,i.product_id,p.name AS product_name,i.option_id,o.color,o.size,
                   i.is_public,i.question,i.created_at,i.answer,i.answered_at,
                   NOT (i.is_public OR i.member_id=:viewer OR p.company_id=:viewer) AS hidden,i.source,i.broadcast_id
            FROM product_inquiries i JOIN products p ON p.id=i.product_id
            LEFT JOIN product_options o ON o.id=i.option_id
            """;

    Page product(long productId, Long cursor, long viewer) {
        return page(
                jdbc.sql(
                                ROWS
                                        + """
                                        WHERE i.product_id=:product AND i.source='PRODUCT' AND NOT p.review_held AND i.id<:cursor
                                        ORDER BY i.id DESC LIMIT :limit
                                        """)
                        .param("product", productId)
                        .param("viewer", viewer),
                cursor,
                false);
    }

    Page mine(long buyer, Long cursor) {
        return page(
                jdbc.sql(
                                ROWS
                                        + """
                                        WHERE i.member_id=:viewer AND i.id<:cursor
                                        ORDER BY i.id DESC LIMIT :limit
                                        """)
                        .param("viewer", buyer),
                cursor,
                false);
    }

    Optional<Entry> one(long buyer, long id) {
        return jdbc.sql(ROWS + " WHERE i.id=:id AND i.member_id=:viewer")
                .param("id", id)
                .param("viewer", buyer)
                .query(Entry.class)
                .optional();
    }

    Page inbox(long company, boolean answered, Long cursor, Long broadcastId) {
        String filter =
                answered
                        ? " AND i.answer IS NOT NULL AND i.id<:cursor ORDER BY i.id DESC"
                        : " AND i.answer IS NULL AND i.id>:cursor ORDER BY i.id";
        String scope =
                broadcastId == null
                        ? ""
                        : " AND i.broadcast_id=:broadcast AND i.is_public AND i.source<>'PRODUCT'";
        var query =
                jdbc.sql(ROWS + " WHERE p.company_id=:viewer " + scope + filter + " LIMIT :limit")
                        .param("viewer", company);
        if (broadcastId != null) query.param("broadcast", broadcastId);
        return page(query, cursor, !answered);
    }

    private Page page(JdbcClient.StatementSpec query, Long cursor, boolean ascending) {
        var rows =
                query.param("cursor", cursor == null ? (ascending ? 0 : Long.MAX_VALUE) : cursor)
                        .param("limit", SIZE + 1)
                        .query(Entry.class)
                        .list();
        // 숨긴 글은 원문, 옵션, 시각, 답변 여부도 응답에 넣지 않는다.
        List<Item> items =
                rows.stream()
                        .limit(SIZE)
                        .<Item>map(row -> row.hidden() ? new Hidden(true) : row)
                        .toList();
        return new Page(items, rows.size() > SIZE ? rows.get(SIZE - 1).id() : null);
    }

    boolean canRecord(long company, long inquiry) {
        return jdbc.sql(
                        """
                        SELECT EXISTS(
                            SELECT 1 FROM product_inquiries i JOIN products p ON p.id=i.product_id
                            JOIN broadcasts b ON b.id=i.broadcast_id AND b.company_id=p.company_id
                            WHERE i.id=:inquiry AND p.company_id=:company AND i.answer IS NULL
                              AND i.is_public AND i.source IN ('LIVE_CHAT','LIVE_AI') AND b.status='LIVE'
                        )
                        """)
                .param("company", company)
                .param("inquiry", inquiry)
                .query(Boolean.class)
                .single();
    }

    boolean lockActive(long buyer) {
        return jdbc.sql(
                        "SELECT id FROM members WHERE id=:buyer AND "
                                + ActiveMembers.CAN_WRITE
                                + " FOR NO KEY UPDATE")
                .param("buyer", buyer)
                .query(Long.class)
                .optional()
                .isPresent();
    }

    boolean canAsk(long productId, Long optionId) {
        return jdbc.sql(
                        """
                        SELECT id FROM published_products p WHERE id=:product
                        AND (:option IS NULL OR EXISTS (
                            SELECT 1 FROM product_options o WHERE o.id=:option AND o.product_id=p.id
                        )) FOR SHARE
                        """)
                .param("product", productId)
                .param("option", optionId, Types.BIGINT)
                .query(Long.class)
                .optional()
                .isPresent();
    }

    Optional<Saved> previous(long buyer, UUID request) {
        return jdbc.sql(
                        """
                        SELECT id,product_id,option_id,is_public,question,source,broadcast_id
                        FROM product_inquiries WHERE member_id=:buyer AND request_id=:request
                        """)
                .param("buyer", buyer)
                .param("request", request)
                .query(Saved.class)
                .optional();
    }

    void requireLiveProduct(long broadcast, long product, long buyer) {
        // 방송 종료와 접수를 직렬화한다. 판매자의 앱이 보내 준 상품 번호도 신뢰하지 않는다.
        if (jdbc.sql(
                        """
                        SELECT b.id FROM broadcasts b
                        JOIN broadcast_products bp ON bp.broadcast_id=b.id
                        JOIN published_products p ON p.id=bp.product_id AND p.company_id=b.company_id
                        WHERE b.id=:broadcast AND b.status='LIVE' AND bp.product_id=:product
                        AND EXISTS (SELECT 1 FROM members WHERE id=:buyer AND role='BUYER')
                        FOR SHARE OF b
                        """)
                .param("broadcast", broadcast)
                .param("product", product)
                .param("buyer", buyer)
                .query(Long.class)
                .optional()
                .isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "방송 중인 상품을 선택해 주세요.");
        }
    }

    boolean insertChat(
            long buyer, long product, long chat, long broadcast, UUID request, String question) {
        return jdbc.sql(
                                """
                                INSERT INTO product_inquiries (member_id,product_id,request_id,is_public,question,source,broadcast_id,chat_id)
                                VALUES (:buyer,:product,:request,true,:question,'LIVE_CHAT',:broadcast,:chat)
                                ON CONFLICT (member_id,request_id) DO NOTHING
                                """)
                        .param("buyer", buyer)
                        .param("product", product)
                        .param("request", request)
                        .param("question", question)
                        .param("broadcast", broadcast)
                        .param("chat", chat)
                        .update()
                == 1;
    }

    Optional<Long> liveChatPosition(long broadcast) {
        return jdbc.sql(
                        """
                        SELECT coalesce((SELECT max(id) FROM chat_messages WHERE broadcast_id=b.id), 0)
                        FROM broadcasts b WHERE b.id=:id AND b.status='LIVE' FOR SHARE OF b
                        """)
                .param("id", broadcast)
                .query(Long.class)
                .optional();
    }

    long insert(long buyer, long productId, Question q, String text) {
        return jdbc.sql(
                        """
                        INSERT INTO product_inquiries (member_id,product_id,option_id,request_id,is_public,question,source,broadcast_id)
                        VALUES (:buyer,:product,:option,:request,:public,:text,:source,:broadcast) RETURNING id
                        """)
                .param("buyer", buyer)
                .param("product", productId)
                .param("option", q.optionId(), Types.BIGINT)
                .param("request", q.requestId())
                .param("source", q.broadcastId() == null ? "PRODUCT" : "LIVE_AI")
                .param("broadcast", q.broadcastId(), Types.BIGINT)
                .param("public", q.isPublic())
                .param("text", text)
                .query(Long.class)
                .single();
    }

    /** 탈퇴와 알림도 회원을 먼저 잠근다. 여러 명이면 알림함과 같은 순서로 기다린다. */
    List<Target> targets(long company, List<Long> ids) {
        return jdbc.sql(
                        """
                        SELECT i.id,i.member_id,i.product_id,i.option_id,i.is_public,i.broadcast_id,i.question
                        FROM product_inquiries i JOIN products p ON p.id=i.product_id
                        JOIN members m ON m.id=i.member_id
                        WHERE p.company_id=:company AND i.id IN (:ids) AND m.withdrawn_at IS NULL
                        ORDER BY m.id,i.id FOR NO KEY UPDATE OF m
                        """)
                .param("company", company)
                .param("ids", ids)
                .query(Target.class)
                .list();
    }

    int answer(List<Long> ids, String text) {
        return jdbc.sql(
                        """
                        UPDATE product_inquiries SET answer=:answer,answered_at=now()
                        WHERE id IN (:ids) AND answer IS NULL
                        """)
                .param("answer", text)
                .param("ids", ids)
                .update();
    }
}
