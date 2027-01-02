package com.tcomuse.address;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class AddressStore {

    private static final String SELECT =
            """
            SELECT id, recipient, phone, zonecode, address, detail, is_default, version
            FROM delivery_addresses
            """;

    private final JdbcClient jdbc;

    AddressStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 기본이 먼저, 그다음 최근에 더한 것부터. */
    List<AddressResponse> find(long memberId) {
        return jdbc.sql(
                        SELECT
                                + """
                                WHERE member_id = :memberId
                                ORDER BY is_default DESC, created_at DESC, id DESC
                                """)
                .param("memberId", memberId)
                .query(AddressResponse.class)
                .list();
    }

    Optional<AddressResponse> find(long memberId, long id) {
        return jdbc.sql(SELECT + "WHERE id = :id AND member_id = :memberId")
                .param("id", id)
                .param("memberId", memberId)
                .query(AddressResponse.class)
                .optional();
    }

    long add(long memberId, AddressRequest.Add request, boolean isDefault, Instant now) {
        return jdbc.sql(
                        """
                        INSERT INTO delivery_addresses
                            (member_id, recipient, phone, zonecode, address, detail, is_default,
                             created_at)
                        VALUES (:memberId, :recipient, :phone, :zonecode, :address, :detail,
                                :isDefault, :now)
                        RETURNING id
                        """)
                .param("memberId", memberId)
                .param("recipient", request.recipient())
                .param("phone", request.phone())
                .param("zonecode", request.zonecode())
                .param("address", request.address())
                .param("detail", request.detail())
                .param("isDefault", isDefault)
                .param("now", Timestamp.from(now))
                .query(Long.class)
                .single();
    }

    void change(long id, AddressRequest.Change request) {
        jdbc.sql(
                        """
                        UPDATE delivery_addresses
                        SET recipient = :recipient, phone = :phone, zonecode = :zonecode,
                            address = :address, detail = :detail, version = version + 1
                        WHERE id = :id
                        """)
                .param("id", id)
                .param("recipient", request.recipient())
                .param("phone", request.phone())
                .param("zonecode", request.zonecode())
                .param("address", request.address())
                .param("detail", request.detail())
                .update();
    }

    /** 앞의 기본을 먼저 푼다. 한 번에 바꾸면 줄을 고치는 순서에 따라 잠깐 둘이 되어 unique에 걸린다. */
    void useByDefault(long memberId, long id) {
        jdbc.sql(
                        """
                        UPDATE delivery_addresses SET is_default = false
                        WHERE member_id = :memberId AND is_default AND id <> :id
                        """)
                .param("memberId", memberId)
                .param("id", id)
                .update();
        jdbc.sql("UPDATE delivery_addresses SET is_default = true WHERE id = :id")
                .param("id", id)
                .update();
    }

    Optional<Long> newest(long memberId) {
        return jdbc.sql(
                        """
                        SELECT id FROM delivery_addresses WHERE member_id = :memberId
                        ORDER BY created_at DESC, id DESC LIMIT 1
                        """)
                .param("memberId", memberId)
                .query(Long.class)
                .optional();
    }

    void remove(long id) {
        jdbc.sql("DELETE FROM delivery_addresses WHERE id = :id").param("id", id).update();
    }

    void copyToOrder(long orderId, AddressResponse seen) {
        jdbc.sql(
                        """
                        INSERT INTO order_deliveries
                            (order_id, recipient, phone, zonecode, address, detail, address_id,
                             address_version)
                        VALUES (:orderId, :recipient, :phone, :zonecode, :address, :detail,
                                :addressId, :version)
                        """)
                .param("orderId", orderId)
                .param("recipient", seen.recipient())
                .param("phone", seen.phone())
                .param("zonecode", seen.zonecode())
                .param("address", seen.address())
                .param("detail", seen.detail())
                .param("addressId", seen.id())
                .param("version", seen.version())
                .update();
    }

    Optional<AddressService.Seen> seenBy(long orderId) {
        return jdbc.sql(
                        """
                        SELECT address_id, address_version AS version
                        FROM order_deliveries WHERE order_id = :orderId
                        """)
                .param("orderId", orderId)
                .query(AddressService.Seen.class)
                .optional();
    }

    void dropFromOrder(long orderId) {
        jdbc.sql("DELETE FROM order_deliveries WHERE order_id = :orderId")
                .param("orderId", orderId)
                .update();
    }
}
