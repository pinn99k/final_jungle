package com.tcomuse.support;

import com.tcomuse.auth.Role;
import com.tcomuse.broadcast.Broadcast;
import com.tcomuse.broadcast.BroadcastRepository;
import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/** 시험마다 자기 회원, 상품, 방송을 만든다. */
@TestComponent
public class Fixtures {

    // 시험이 느려지지 않게 가장 약한 세기로 한 번만 만든다.
    private static final String PASSWORD_HASH =
            new BCryptPasswordEncoder(4).encode(Browser.PASSWORD);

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
                        INSERT INTO members (id, email, password_hash, nickname, role, created_at)
                        SELECT id, 'member-' || id || '@tcomuse.test', :hash, '시험 회원 ' || id, :role, now()
                        FROM nextval(pg_get_serial_sequence('members', 'id')) AS id
                        RETURNING id
                        """)
                .param("hash", PASSWORD_HASH)
                .param("role", role.name())
                .query(Long.class)
                .single();
    }

    /** {@link #member}로 만든 회원의 닉네임. */
    public static String nicknameOf(long memberId) {
        return "시험 회원 " + memberId;
    }

    /** 이 방송을 진행하는 사람의 닉네임. */
    public String hostNicknameOf(Broadcast broadcast) {
        return nicknameOf(
                jdbc.sql("SELECT host_id FROM broadcasts WHERE id = :id")
                        .param("id", broadcast.getId())
                        .query(Long.class)
                        .single());
    }

    static String emailOf(long memberId) {
        return "member-" + memberId + "@tcomuse.test";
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

    public void changePrice(Product product, int price) {
        jdbc.sql("UPDATE products SET price = :price WHERE id = :id")
                .param("price", price)
                .param("id", product.id())
                .update();
    }

    public int stock(Product product) {
        return jdbc.sql("SELECT stock FROM product_options WHERE id = :id")
                .param("id", product.optionId())
                .query(Integer.class)
                .single();
    }

    /** 이 상품이 든 주문의 수. */
    public int orders(Product product) {
        return jdbc.sql("SELECT count(*) FROM order_items WHERE option_id = :id")
                .param("id", product.optionId())
                .query(Integer.class)
                .single();
    }

    /** 문장으로 찾을 수 있는 상품. 종류는 처음 목록에 있는 이름이고, 색은 없어도 된다. */
    public Product searchable(String kind, String color, int price, int stock, String... tags) {
        Product product = product(price, stock);
        jdbc.sql(
                        """
                        UPDATE products SET colors = array_remove(ARRAY[:color]::text[], NULL), tags = :tags,
                            kind_id = (SELECT id FROM product_kinds WHERE name = :kind)
                        WHERE id = :id
                        """)
                .param("color", color)
                .param("tags", tags)
                .param("kind", kind)
                .param("id", product.id())
                .update();
        return product;
    }

    /** 아직 켜지 않은 방송. */
    public Broadcast scheduledBroadcast(long companyId, long hostId, Instant scheduledAt) {
        long id =
                jdbc.sql(
                                """
                                INSERT INTO broadcasts
                                    (title, company_id, host_id, status, scheduled_at, created_at)
                                VALUES ('시험 방송', :company, :host, 'SCHEDULED', :at, now())
                                RETURNING id
                                """)
                        .param("company", companyId)
                        .param("host", hostId)
                        .param("at", Timestamp.from(scheduledAt))
                        .query(Long.class)
                        .single();
        return broadcasts.findById(id).orElseThrow();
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
