package com.tcomuse.demo;

import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 시연 자료(R-006). 테스트 계정이 있을 때만 넣고, 여러 번 켜도 같은 상태가 된다.
 *
 * <p>끝난 방송은 다시 켤 수 없으므로, 앱을 켤 때마다 켤 수 있는 방송을 세 개로 채우고 시연 상품의 재고를 처음으로 되돌린다.
 */
@Component
@Order(DemoDataInitializer.AFTER_TEST_ACCOUNTS)
class DemoDataInitializer implements ApplicationRunner {

    static final int AFTER_TEST_ACCOUNTS = 100;

    private static final Logger log = LoggerFactory.getLogger(DemoDataInitializer.class);
    private static final int READY_BROADCASTS = 3;
    private static final String TITLE = "겨울 옷 특가";
    private static final List<DemoProduct> PRODUCTS =
            List.of(
                    new DemoProduct(
                            "소프트 니트", "/demo/knit.svg", 39_000, 10, "울 70%, 나일론 30%", "손세탁"),
                    new DemoProduct(
                            "숏 패딩", "/demo/padding.svg", 90_000, 5, "겉감 나일론, 충전재 오리털", "드라이클리닝"),
                    new DemoProduct(
                            "울 코트", "/demo/coat.svg", 120_000, 1, "울 80%, 폴리에스터 20%", "드라이클리닝"));

    private record DemoProduct(
            String name, String imageUrl, int price, int stock, String material, String care) {}

    private final JdbcClient jdbc;

    DemoDataInitializer(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Optional<Long> company = memberId("company@tcomuse.test");
        Optional<Long> host = memberId("showhost@tcomuse.test");
        if (company.isEmpty() || host.isEmpty()) {
            log.info("Demo data skipped: no test accounts");
            return;
        }
        List<Long> productIds =
                PRODUCTS.stream().map(product -> prepare(company.get(), product)).toList();
        int ready =
                jdbc.sql(
                                """
                                SELECT count(*) FROM broadcasts
                                WHERE host_id = :host AND title = :title AND status = 'SCHEDULED'
                                """)
                        .param("host", host.get())
                        .param("title", TITLE)
                        .query(Integer.class)
                        .single();
        for (int i = ready; i < READY_BROADCASTS; i++) {
            addBroadcast(company.get(), host.get(), productIds);
        }
    }

    private Optional<Long> memberId(String email) {
        return jdbc.sql("SELECT id FROM members WHERE email = :email")
                .param("email", email)
                .query(Long.class)
                .optional();
    }

    private long prepare(long companyId, DemoProduct product) {
        long productId =
                jdbc.sql("SELECT id FROM products WHERE company_id = :company AND name = :name")
                        .param("company", companyId)
                        .param("name", product.name())
                        .query(Long.class)
                        .optional()
                        .orElseGet(() -> addProduct(companyId, product));
        jdbc.sql(
                        """
                        INSERT INTO product_options (product_id, stock) VALUES (:product, :stock)
                        ON CONFLICT (product_id, color, size) DO UPDATE SET stock = EXCLUDED.stock
                        """)
                .param("product", productId)
                .param("stock", product.stock())
                .update();
        return productId;
    }

    private long addProduct(long companyId, DemoProduct product) {
        return jdbc.sql(
                        """
                        INSERT INTO products
                            (company_id, name, image_url, price, material, care, created_at)
                        VALUES (:company, :name, :imageUrl, :price, :material, :care, now())
                        RETURNING id
                        """)
                .param("company", companyId)
                .param("name", product.name())
                .param("imageUrl", product.imageUrl())
                .param("price", product.price())
                .param("material", product.material())
                .param("care", product.care())
                .query(Long.class)
                .single();
    }

    private void addBroadcast(long companyId, long hostId, List<Long> productIds) {
        long broadcastId =
                jdbc.sql(
                                """
                                INSERT INTO broadcasts
                                    (title, company_id, host_id, status, scheduled_at, created_at)
                                VALUES (:title, :company, :host, 'SCHEDULED', now(), now())
                                RETURNING id
                                """)
                        .param("title", TITLE)
                        .param("company", companyId)
                        .param("host", hostId)
                        .query(Long.class)
                        .single();
        for (int i = 0; i < productIds.size(); i++) {
            jdbc.sql("INSERT INTO broadcast_products VALUES (:broadcast, :product, :position)")
                    .param("broadcast", broadcastId)
                    .param("product", productIds.get(i))
                    .param("position", i + 1)
                    .update();
        }
    }
}
