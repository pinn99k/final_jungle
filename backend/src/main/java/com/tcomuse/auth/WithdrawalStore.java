package com.tcomuse.auth;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 탈퇴가 읽고 지우는 것. 한 트랜잭션에서 {@link #lock}을 먼저 부른다. */
@Repository
class WithdrawalStore {

    private final JdbcClient jdbc;

    WithdrawalStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * 회원 줄을 잠근다. 주문은 물론이고, 로그인이 마지막에 회원을 다시 보는 것({@link MemberRepository#findPasswordHash})까지 기다리게
     * 하는 가장 강한 잠금이다. 확인한 비밀번호가 그사이 바뀌었거나 이미 탈퇴했으면 거짓.
     */
    boolean lock(long memberId, String checkedHash) {
        return jdbc.sql(
                        """
                        SELECT id FROM members
                        WHERE id = :id AND password_hash = :hash AND withdrawn_at IS NULL
                        FOR UPDATE
                        """)
                .param("id", memberId)
                .param("hash", checkedHash)
                .query(Long.class)
                .optional()
                .isPresent();
    }

    /** 시간이 지난 임시 계정의 줄을 {@link #lock}처럼 잠근다. 그사이 지웠으면 거짓. */
    boolean lockExpired(long memberId) {
        return jdbc.sql(
                        """
                        SELECT id FROM members
                        WHERE id = :id AND expires_at <= now() AND withdrawn_at IS NULL
                        FOR UPDATE
                        """)
                .param("id", memberId)
                .query(Long.class)
                .optional()
                .isPresent();
    }

    /** 지울 때가 된 임시 계정. 건너뛰는 사람이 많아도 뒤의 사람이 밀리지 않게 한 번에 모두 읽는다. 번호뿐이라 많아도 작다. */
    List<Long> findExpired() {
        return jdbc.sql(
                        """
                        SELECT id FROM members
                        WHERE expires_at <= now() AND withdrawn_at IS NULL
                        ORDER BY expires_at
                        """)
                .query(Long.class)
                .list();
    }

    /** 결제 중인 주문이 있거나, 돌려주지 않은 환불이 있는지. 여러 번 해 보고 그만둔 환불도 돌려주지 않은 것이다. */
    boolean hasUnfinishedTrade(long memberId) {
        return jdbc.sql(
                        """
                        SELECT EXISTS (
                            SELECT 1 FROM orders o LEFT JOIN payments p ON p.order_id = o.id
                            WHERE o.buyer_id = :id
                              AND (o.status = 'PENDING' OR p.status IN ('READY', 'CONFIRMING'))
                        ) OR EXISTS (
                            SELECT 1 FROM refunds r JOIN orders o ON o.id = r.order_id
                            WHERE o.buyer_id = :id AND r.refunded_at IS NULL
                        )
                        """)
                .param("id", memberId)
                .query(Boolean.class)
                .single();
    }

    /** 회원 줄은 주문 기록이 가리켜 남기고, 누구인지 알 수 있는 값을 지운다. 주문, 결제, 채팅, 좋아요, 방송 기록은 건드리지 않는다. */
    void erase(long memberId, Instant now) {
        for (String table :
                new String[] {
                    "cart_items WHERE buyer_id",
                    "product_wishes WHERE member_id",
                    "product_inquiries WHERE member_id",
                    "notifications WHERE member_id",
                    "member_optional_info WHERE member_id",
                    "delivery_addresses WHERE member_id"
                }) {
            jdbc.sql("DELETE FROM " + table + " = :id").param("id", memberId).update();
        }
        // 주문 내역은 유지하되 구매자가 남긴 문의와 기업의 답변은 함께 지운다.
        jdbc.sql(
                        "DELETE FROM order_inquiries WHERE order_id IN (SELECT id FROM orders WHERE buyer_id = :id)")
                .param("id", memberId)
                .update();
        // 주문 기록은 남기되 받는 곳은 지운다(R-021). 결제나 환불이 끝나지 않았으면 여기까지 오지 않는다.
        jdbc.sql(
                        """
                        DELETE FROM order_deliveries
                        WHERE order_id IN (SELECT id FROM orders WHERE buyer_id = :id)
                        """)
                .param("id", memberId)
                .update();
        jdbc.sql(
                        """
                        UPDATE members
                        SET email = NULL, nickname = NULL, password_hash = :locked, withdrawn_at = :now
                        WHERE id = :id
                        """)
                .param("locked", Member.LOCKED_PASSWORD)
                .param("now", Timestamp.from(now))
                .param("id", memberId)
                .update();
    }
}
