package com.tcomuse.support;

import com.tcomuse.auth.Role;
import com.tcomuse.broadcast.Broadcast;
import com.tcomuse.broadcast.BroadcastRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.jdbc.core.simple.JdbcClient;

/** 시험마다 자기 회원, 상품, 방송을 만든다. */
@TestComponent
public class Fixtures {

    private final JdbcClient jdbc;
    private final BroadcastRepository broadcasts;

    Fixtures(JdbcClient jdbc, BroadcastRepository broadcasts) {
        this.jdbc = jdbc;
        this.broadcasts = broadcasts;
    }

    public record Product(long id, long optionId, int price, long companyId) {}

    /** 새 회원의 번호. */
    public long member(Role role) {
        return jdbc.sql(
                        """
                        INSERT INTO members (email, password_hash, nickname, role, created_at)
                        VALUES (:email, '!', '시험 회원', :role, now()) RETURNING id
                        """)
                .param("email", UUID.randomUUID() + "@tcomuse.test")
                .param("role", role.name())
                .query(Long.class)
                .single();
    }

    public Product product(int price, int stock) {
        return product(member(Role.COMPANY), price, stock);
    }

    public Product product(long companyId, int price, int stock) {
        long id =
                jdbc.sql(
                                """
                                INSERT INTO products (company_id, name, image_url, price, created_at)
                                VALUES (:company, '시험 상품', '/x.svg', :price, now()) RETURNING id
                                """)
                        .param("company", companyId)
                        .param("price", price)
                        .query(Long.class)
                        .single();
        long optionId =
                jdbc.sql(
                                """
                                INSERT INTO product_options (product_id, stock)
                                VALUES (:product, :stock) RETURNING id
                                """)
                        .param("product", id)
                        .param("stock", stock)
                        .query(Long.class)
                        .single();
        return new Product(id, optionId, price, companyId);
    }

    /** {@code startedAt}에 켜져 지금 방송 중인 방송. 담은 순서가 소개할 순서다. */
    public Broadcast liveBroadcast(Instant startedAt, Product... products) {
        long companyId = products.length == 0 ? member(Role.COMPANY) : products[0].companyId();
        for (Product product : products) {
            if (product.companyId() != companyId) {
                throw new IllegalArgumentException("한 방송에는 같은 기업의 상품만 담을 수 있습니다.");
            }
        }
        long id =
                jdbc.sql(
                                """
                                INSERT INTO broadcasts
                                    (title, company_id, host_id, status, scheduled_at, started_at, created_at)
                                VALUES ('시험 방송', :company, :host, 'LIVE', :at, :at, now())
                                RETURNING id
                                """)
                        .param("company", companyId)
                        .param("host", member(Role.SHOWHOST))
                        .param("at", Timestamp.from(startedAt))
                        .query(Long.class)
                        .single();
        for (int i = 0; i < products.length; i++) {
            jdbc.sql("INSERT INTO broadcast_products VALUES (:broadcast, :product, :position)")
                    .param("broadcast", id)
                    .param("product", products[i].id())
                    .param("position", i + 1)
                    .update();
        }
        return broadcasts.findById(id).orElseThrow();
    }
}
