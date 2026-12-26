package com.tcomuse.support;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;

/** 시험마다 자기 회원, 상품, 방송을 만든다. */
@TestComponent
public class Fixtures {

    private final JdbcClient jdbc;
    private final PasswordEncoder encoder;

    Fixtures(JdbcClient jdbc, PasswordEncoder encoder) {
        this.jdbc = jdbc;
        this.encoder = encoder;
    }

    public record Product(long id, long optionId, int price) {}

    public record Broadcast(long id, List<Product> products) {

        public Product product(int index) {
            return products.get(index);
        }
    }

    /** 테스트 계정 말고 다른 사람이 필요할 때. 이메일을 돌려준다. */
    public String member(String role) {
        String email = UUID.randomUUID() + "@tcomuse.test";
        jdbc.sql(
                        """
                        INSERT INTO members (email, password_hash, nickname, role, created_at)
                        VALUES (:email, :password, '다른 사람', :role, now())
                        """)
                .param("email", email)
                .param("password", encoder.encode(Browser.PASSWORD))
                .param("role", role)
                .update();
        return email;
    }

    public Product product(int price, int stock) {
        long productId =
                jdbc.sql(
                                """
                                INSERT INTO products (company_id, name, image_url, price, created_at)
                                VALUES (:company, '시험 상품', '/x.svg', :price, now()) RETURNING id
                                """)
                        .param("company", memberId(Browser.COMPANY))
                        .param("price", price)
                        .query(Long.class)
                        .single();
        long optionId =
                jdbc.sql(
                                """
                                INSERT INTO product_options (product_id, stock)
                                VALUES (:product, :stock) RETURNING id
                                """)
                        .param("product", productId)
                        .param("stock", stock)
                        .query(Long.class)
                        .single();
        return new Product(productId, optionId, price);
    }

    /** 테스트 계정의 쇼호스트가 맡고, 테스트 계정의 기업이 맡긴 시작 전 방송. */
    public Broadcast broadcast(Product... products) {
        return broadcast(Browser.HOST, products);
    }

    public Broadcast broadcast(String host, Product... products) {
        long id =
                jdbc.sql(
                                """
                                INSERT INTO broadcasts
                                    (title, company_id, host_id, status, scheduled_at, created_at)
                                VALUES ('시험 방송', :company, :host, 'SCHEDULED', now(), now())
                                RETURNING id
                                """)
                        .param("company", memberId(Browser.COMPANY))
                        .param("host", memberId(host))
                        .query(Long.class)
                        .single();
        for (int i = 0; i < products.length; i++) {
            jdbc.sql("INSERT INTO broadcast_products VALUES (:broadcast, :product, :position)")
                    .param("broadcast", id)
                    .param("product", products[i].id())
                    .param("position", i + 1)
                    .update();
        }
        return new Broadcast(id, Arrays.asList(products));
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

    /** 이 상품이 담긴 주문의 수. */
    public int orders(Product product) {
        return jdbc.sql("SELECT count(*) FROM order_items WHERE option_id = :id")
                .param("id", product.optionId())
                .query(Integer.class)
                .single();
    }

    public List<String> events(Broadcast broadcast) {
        return jdbc.sql("SELECT type FROM broadcast_events WHERE broadcast_id = :id ORDER BY id")
                .param("id", broadcast.id())
                .query(String.class)
                .list();
    }

    private long memberId(String email) {
        return jdbc.sql("SELECT id FROM members WHERE email = :email")
                .param("email", email)
                .query(Long.class)
                .single();
    }
}
