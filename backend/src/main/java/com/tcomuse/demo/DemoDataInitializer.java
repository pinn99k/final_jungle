package com.tcomuse.demo;

import com.tcomuse.auth.Role;
import com.tcomuse.broadcast.Broadcast;
import com.tcomuse.broadcast.BroadcastEventStore;
import com.tcomuse.broadcast.BroadcastRepository;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 시연 자료(R-006). 다른 플로우가 아직이어도 자기 플로우를 시작할 수 있게, 시작 전, 방송 중, 끝난 방송을 하나씩 넣는다.
 *
 * <p>빈 DB에 한 번만 넣는다. 처음 상태로 되돌리려면 DB를 비우고 앱을 다시 켠다.
 */
@Component
@Profile("local")
@Order(1)
class DemoDataInitializer implements ApplicationRunner {

    static final String LIVE_TITLE = "겨울 옷 특가";

    private static final String HOST = "showhost@tcomuse.test";
    private static final String BUYER = "buyer@tcomuse.test";
    private static final String COMPANY = "company@tcomuse.test";
    private static final String ADMIN = "admin@tcomuse.test";

    private static final Duration KNIT_SHOWN = Duration.ofSeconds(10);
    private static final Duration PADDING_SHOWN = Duration.ofSeconds(200);

    private final JdbcClient jdbc;
    private final BroadcastRepository broadcasts;
    private final BroadcastEventStore events;

    DemoDataInitializer(
            JdbcClient jdbc, BroadcastRepository broadcasts, BroadcastEventStore events) {
        this.jdbc = jdbc;
        this.broadcasts = broadcasts;
        this.events = events;
    }

    private record Product(long id, long optionId, String name, int price) {}

    /** 문장으로 찾을 때 쓰는 것. 종류와 색은 마이그레이션이 넣은 목록에 있는 이름이다. */
    private record Found(String kind, String color, String... tags) {}

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (alreadyThere()) {
            return;
        }
        long host = member(HOST, "수아", Role.SHOWHOST);
        long buyer = member(BUYER, "지민", Role.BUYER);
        long company = member(COMPANY, "포근상점", Role.COMPANY);
        member(ADMIN, "운영자", Role.ADMIN);

        Product knit =
                product(
                        company,
                        "소프트 니트",
                        "/demo/knit.svg",
                        39_000,
                        10,
                        "울 70%, 나일론 30%",
                        new Found("니트", "베이지색", "따뜻한", "출근용"));
        Product padding =
                product(
                        company,
                        "숏 패딩",
                        "/demo/padding.svg",
                        90_000,
                        5,
                        "겉감 나일론, 충전재 오리털",
                        new Found("패딩", "검은색", "얇은", "가벼운", "출근용"));
        Product coat =
                product(
                        company,
                        "울 코트",
                        "/demo/coat.svg",
                        120_000,
                        1,
                        "울 80%, 폴리에스터 20%",
                        new Found("코트", "회색", "두꺼운", "하객룩"));
        List<Product> products = List.of(knit, padding, coat);

        // DB는 마이크로초까지만 저장한다. 넣은 값과 다시 읽은 값이 달라지지 않게 자른다.
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        live(company, host, buyer, products, now.minus(Duration.ofMinutes(5)));
        scheduled(company, host, products, now.plus(Duration.ofDays(1)));
        ended(company, host, buyer, products, now.minus(Duration.ofDays(1)));
    }

    private void live(
            long company, long host, long buyer, List<Product> products, Instant startedAt) {
        long id = addBroadcast(company, host, LIVE_TITLE, "LIVE", startedAt, startedAt, null);
        addProducts(id, products);
        Broadcast broadcast = broadcasts.findById(id).orElseThrow();
        showKnitThenPadding(broadcast, products, startedAt);
        events.entered(broadcast, UUID.randomUUID(), buyer, startedAt.plus(Duration.ofSeconds(30)));
        addChat(broadcast, buyer, "세탁기 돌려도 돼요?", startedAt.plus(Duration.ofSeconds(240)));
    }

    private void scheduled(long company, long host, List<Product> products, Instant at) {
        long id = addBroadcast(company, host, "신상 코트 미리 보기", "SCHEDULED", at, null, null);
        addProducts(id, products);
    }

    /** 리포트에 들어온 사람 3명, 구매 1건, 90,000원이 나와야 하는 방송. */
    private void ended(
            long company, long host, long buyer, List<Product> products, Instant startedAt) {
        Instant endedAt = startedAt.plus(Duration.ofMinutes(20));
        long id = addBroadcast(company, host, "어제 한 니트 방송", "ENDED", startedAt, startedAt, endedAt);
        addProducts(id, products);
        Broadcast broadcast = broadcasts.findById(id).orElseThrow();
        showKnitThenPadding(broadcast, products, startedAt);
        events.entered(broadcast, UUID.randomUUID(), buyer, startedAt.plus(Duration.ofSeconds(30)));
        events.entered(broadcast, UUID.randomUUID(), null, startedAt.plus(Duration.ofSeconds(45)));
        events.entered(broadcast, UUID.randomUUID(), null, startedAt.plus(Duration.ofSeconds(600)));
        addChat(broadcast, buyer, "패딩 너무 두껍지 않아요?", startedAt.plus(Duration.ofSeconds(230)));
        addOrder(broadcast, buyer, products.get(1), startedAt.plus(Duration.ofSeconds(302)));
        events.ended(broadcast, endedAt);
    }

    private void showKnitThenPadding(
            Broadcast broadcast, List<Product> products, Instant startedAt) {
        events.started(broadcast, startedAt);
        events.productChanged(broadcast, products.get(0).id(), startedAt.plus(KNIT_SHOWN));
        events.productChanged(broadcast, products.get(1).id(), startedAt.plus(PADDING_SHOWN));
    }

    private boolean alreadyThere() {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM broadcasts WHERE title = :title)")
                .param("title", LIVE_TITLE)
                .query(Boolean.class)
                .single();
    }

    private long member(String email, String nickname, Role role) {
        // 비밀번호를 만든 적이 없다는 표시라 이대로는 로그인할 수 없다. 환경변수로 정한 비밀번호를 TestAccountInitializer가 채운다.
        return jdbc.sql(
                        """
                        INSERT INTO members (email, password_hash, nickname, role, created_at)
                        VALUES (:email, '!', :nickname, :role, now()) RETURNING id
                        """)
                .param("email", email)
                .param("nickname", nickname)
                .param("role", role.name())
                .query(Long.class)
                .single();
    }

    private Product product(
            long company,
            String name,
            String imageUrl,
            int price,
            int stock,
            String material,
            Found found) {
        long id =
                jdbc.sql(
                                """
                                INSERT INTO products
                                    (company_id, name, image_url, price, material, care,
                                     kind_id, colors, tags, created_at)
                                VALUES (:company, :name, :imageUrl, :price, :material, '드라이클리닝',
                                        (SELECT id FROM product_kinds WHERE domain = '의류' AND name = :kind),
                                        array_remove(ARRAY[:color]::text[], NULL), :tags, now())
                                RETURNING id
                                """)
                        .param("company", company)
                        .param("name", name)
                        .param("imageUrl", imageUrl)
                        .param("price", price)
                        .param("material", material)
                        .param("kind", found.kind())
                        .param("color", found.color())
                        .param("tags", found.tags())
                        .query(Long.class)
                        .single();
        long optionId =
                jdbc.sql(
                                """
                                INSERT INTO product_options (product_id, color, stock)
                                VALUES (:product, :color, :stock) RETURNING id
                                """)
                        .param("product", id)
                        .param("color", found.color())
                        .param("stock", stock)
                        .query(Long.class)
                        .single();
        return new Product(id, optionId, name, price);
    }

    private long addBroadcast(
            long company,
            long host,
            String title,
            String status,
            Instant scheduledAt,
            Instant startedAt,
            Instant endedAt) {
        return jdbc.sql(
                        """
                        INSERT INTO broadcasts
                            (title, company_id, host_id, status,
                             scheduled_at, started_at, ended_at, end_reason, created_at)
                        VALUES (:title, :company, :host, :status,
                                :scheduledAt, :startedAt, :endedAt, :endReason, now())
                        RETURNING id
                        """)
                .param("title", title)
                .param("company", company)
                .param("host", host)
                .param("status", status)
                .param("scheduledAt", Timestamp.from(scheduledAt))
                .param("startedAt", timestamp(startedAt), Types.TIMESTAMP)
                .param("endedAt", timestamp(endedAt), Types.TIMESTAMP)
                .param("endReason", endedAt == null ? null : "HOST", Types.VARCHAR)
                .query(Long.class)
                .single();
    }

    private void addProducts(long broadcastId, List<Product> products) {
        for (int i = 0; i < products.size(); i++) {
            jdbc.sql("INSERT INTO broadcast_products VALUES (:broadcast, :product, :position)")
                    .param("broadcast", broadcastId)
                    .param("product", products.get(i).id())
                    .param("position", i + 1)
                    .update();
        }
    }

    private void addChat(Broadcast broadcast, long memberId, String body, Instant at) {
        jdbc.sql(
                        """
                        INSERT INTO chat_messages
                            (broadcast_id, member_id, client_id, body, sent_at, offset_ms)
                        VALUES (:broadcast, :member, gen_random_uuid(), :body, :at, :offsetMs)
                        """)
                .param("broadcast", broadcast.getId())
                .param("member", memberId)
                .param("body", body)
                .param("at", Timestamp.from(at))
                .param("offsetMs", broadcast.offsetMsAt(at))
                .update();
    }

    private void addOrder(Broadcast broadcast, long buyerId, Product product, Instant at) {
        long orderId =
                jdbc.sql(
                                """
                                INSERT INTO orders
                                    (buyer_id, broadcast_id, offset_ms, request_id, total_amount, ordered_at)
                                VALUES (:buyer, :broadcast, :offsetMs, gen_random_uuid(), :total, :at)
                                RETURNING id
                                """)
                        .param("buyer", buyerId)
                        .param("broadcast", broadcast.getId())
                        .param("offsetMs", broadcast.offsetMsAt(at))
                        .param("total", product.price())
                        .param("at", Timestamp.from(at))
                        .query(Long.class)
                        .single();
        jdbc.sql(
                        """
                        INSERT INTO order_items
                            (order_id, option_id, product_name, unit_price, quantity)
                        VALUES (:order, :option, :name, :price, 1)
                        """)
                .param("order", orderId)
                .param("option", product.optionId())
                .param("name", product.name())
                .param("price", product.price())
                .update();
    }

    private static Timestamp timestamp(Instant at) {
        return at == null ? null : Timestamp.from(at);
    }
}
