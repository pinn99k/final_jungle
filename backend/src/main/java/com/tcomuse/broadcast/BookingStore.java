package com.tcomuse.broadcast;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 방송을 만들 때 회원과 상품을 확인하고, 소개할 상품을 순서대로 담는다. */
@Repository
class BookingStore {

    /** 방송을 맡길 수 있는 사람. */
    record Host(long id, String nickname) {}

    private final JdbcClient jdbc;

    BookingStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<Host> findHosts() {
        return jdbc.sql(
                        "SELECT id, nickname FROM members WHERE role = 'SHOWHOST' ORDER BY nickname, id")
                .query(Host.class)
                .list();
    }

    /**
     * 이 기업의 방송을 켤 수 있는 사람이 아니면 {@code false}. 쇼호스트이거나 그 기업 자신이어야 한다. 버튼을 여러 번 눌러도 방송이 하나만 생기게, 저장이
     * 끝날 때까지 그 회원의 줄을 잠근다. 채팅처럼 회원을 가리키기만 하는 저장은 막지 않는 잠금이다.
     */
    boolean lockHost(long companyId, long hostId) {
        return jdbc.sql(
                        """
                        SELECT id FROM members
                        WHERE id = :id AND (role = 'SHOWHOST' OR id = :company)
                        FOR NO KEY UPDATE
                        """)
                .param("id", hostId)
                .param("company", companyId)
                .query(Long.class)
                .optional()
                .isPresent();
    }

    /** 이 기업이 같은 진행자와 같은 제목으로 만든 방송이 아직 시작 전인가. */
    boolean hasWaiting(long companyId, long hostId, String title) {
        return jdbc.sql(
                        """
                        SELECT EXISTS (SELECT 1 FROM broadcasts
                        WHERE company_id = :company AND host_id = :host AND title = :title
                          AND status = 'SCHEDULED')
                        """)
                .param("company", companyId)
                .param("host", hostId)
                .param("title", title)
                .query(Boolean.class)
                .single();
    }

    /**
     * 모두 이 기업이 올린 상품이 아니면 {@code false}. {@code productIds}에는 같은 번호가 두 번 없어야 한다.
     *
     * <p>방송이 저장될 때까지 가격을 바꾸지 못하게 잠근다. 잠그지 않으면 가격을 바꾸는 쪽이 아직 저장되지 않은 이 방송을 못 보고, 방송이 켜진 뒤에 가격이
     * 바뀐다(결정 #380).
     */
    boolean lockProducts(long companyId, List<Long> productIds) {
        if (productIds.isEmpty()) {
            return true;
        }
        List<Long> owned =
                jdbc.sql(
                                """
                                SELECT id FROM published_products
                                WHERE company_id = :company AND id IN (:ids)
                                ORDER BY id
                                FOR SHARE
                                """)
                        .param("company", companyId)
                        .param("ids", productIds)
                        .query(Long.class)
                        .list();
        return owned.size() == productIds.size();
    }

    void addProducts(long broadcastId, List<Long> productIds) {
        for (int i = 0; i < productIds.size(); i++) {
            jdbc.sql(
                            """
                            INSERT INTO broadcast_products (broadcast_id, product_id, position)
                            VALUES (:broadcast, :product, :position)
                            """)
                    .param("broadcast", broadcastId)
                    .param("product", productIds.get(i))
                    .param("position", i + 1)
                    .update();
        }
    }
}
