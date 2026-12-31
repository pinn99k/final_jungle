package com.tcomuse.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.tcomuse.auth.Role;
import com.tcomuse.broadcast.Broadcast;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 올린 상품의 가격과 재고를 바꾼다. */
@IntegrationTest
class ProductChangeTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private ObjectMapper json;
    @Autowired private PlatformTransactionManager transactions;

    private Product padding;
    private Browser company;

    @BeforeEach
    void setUp() {
        padding = fixtures.product(90_000, 10);
        company = Browser.as(port, padding.companyId());
    }

    @Test
    @DisplayName("T-380-1 가격과 재고를 바꾸면 손님에게 새 값이 보이고, 누가 언제 얼마로 바꿨는지 남는다")
    void changesAndRecords() throws Exception {
        Instant start = Instant.now().minusSeconds(1);

        Answer answer =
                change(padding, Map.of("price", price(90_000, 85_000), "stocks", stock(10, 15)));

        assertThat(answer.status()).isEqualTo(200);
        assertThat(answer.data().path("price").asInt()).isEqualTo(85_000);
        assertThat(answer.data().at("/options/0/stock").asInt()).isEqualTo(15);
        assertThat(company.get(mine(padding)).data()).isEqualTo(answer.data());
        Browser visitor = Browser.visit(port);
        assertThat(visitor.get("/api/products/" + padding.id()).data().path("price").asInt())
                .isEqualTo(85_000);

        Change change = onlyChange(padding);
        assertThat(change.changedBy()).isEqualTo(padding.companyId());
        assertThat(change.changedAt()).isBetween(start, Instant.now().plusSeconds(1));
        String option = String.valueOf(padding.optionId());
        assertThat(json.readTree(change.before()))
                .isEqualTo(json.valueToTree(Map.of("price", 90_000, "stocks", Map.of(option, 10))));
        assertThat(json.readTree(change.after()))
                .isEqualTo(json.valueToTree(Map.of("price", 85_000, "stocks", Map.of(option, 15))));
    }

    @Test
    @DisplayName("T-380-1 바꾼 것만 기록에 담는다")
    void recordsOnlyWhatChanged() throws Exception {
        change(padding, Map.of("price", price(90_000, 90_000), "stocks", stock(10, 0)));

        assertThat(json.readTree(onlyChange(padding).before()).has("price")).isFalse();
        assertThat(fixtures.stock(padding)).isZero();
        assertThat(priceOf(padding)).isEqualTo(90_000);
    }

    @Test
    @DisplayName("T-380-2 남의 상품은 없는 상품과 똑같이 답하고 바뀌지 않는다")
    void hidesOthers() {
        Browser other = Browser.as(port, fixtures.member(Role.COMPANY));
        Map<String, Object> cheaper = Map.of("price", price(90_000, 100), "stocks", stock(10, 0));

        Answer others = other.patch(UUID.randomUUID(), mine(padding), cheaper);
        Answer missing = other.patch(UUID.randomUUID(), "/api/products/mine/0", cheaper);

        assertThat(others.status()).isEqualTo(404);
        assertThat(others.body()).isEqualTo(missing.body());
        assertThat(other.get(mine(padding)).body())
                .isEqualTo(other.get("/api/products/mine/0").body())
                .isEqualTo(missing.body());
        assertUntouched(padding);
    }

    @Test
    @DisplayName("T-380-2 소비자, 쇼호스트, 로그인하지 않은 사람은 보지도 바꾸지도 못한다")
    void onlyCompany() {
        Map<String, Object> cheaper = Map.of("price", price(90_000, 100));
        for (Role role : List.of(Role.BUYER, Role.SHOWHOST)) {
            Browser someone = Browser.as(port, fixtures.member(role));
            assertThat(someone.get(mine(padding)).status()).isEqualTo(403);
            assertThat(someone.patch(UUID.randomUUID(), mine(padding), cheaper).status())
                    .isEqualTo(403);
        }
        Browser visitor = Browser.visit(port);
        assertThat(visitor.get(mine(padding)).status()).isEqualTo(401);
        assertThat(visitor.patch(UUID.randomUUID(), mine(padding), cheaper).status())
                .isEqualTo(401);
        assertUntouched(padding);
    }

    @Test
    @DisplayName("T-380-3 방송에서 팔고 있으면 가격은 못 바꾸고, 재고는 바뀌어 2초 안에 방송 화면에 간다")
    void locksPriceOnAir() throws Exception {
        Broadcast broadcast = fixtures.liveBroadcast(Instant.now(), padding);
        var inbox = Browser.visit(port).connect().listenBroadcast(broadcast.getId());

        Answer both =
                change(padding, Map.of("price", price(90_000, 85_000), "stocks", stock(10, 15)));
        assertThat(both.errorCode()).isEqualTo("INVALID_STATE");
        assertUntouched(padding);

        Answer stockOnly = change(padding, Map.of("stocks", stock(10, 15)));
        assertThat(stockOnly.status()).isEqualTo(200);
        assertThat(stockOnly.data().path("priceLocked").asBoolean()).isTrue();
        JsonNode news = inbox.poll(2, TimeUnit.SECONDS);
        assertThat(news).as("2초 안에 온 소식").isNotNull();
        assertThat(news.path("type").asText()).isEqualTo("STOCK_CHANGED");
        assertThat(news.at("/data/stocks/0/stock").asInt()).isEqualTo(15);
    }

    @Test
    @DisplayName("T-380-3 방송이 끝나도 그 방송에서 살 수 있는 5분 동안은 가격을 못 바꾼다")
    void locksPriceUntilOrdersClose() {
        Broadcast broadcast = fixtures.liveBroadcast(Instant.now(), padding);
        Map<String, Object> cheaper = Map.of("price", price(90_000, 85_000));

        endedAgo(broadcast, Duration.ofMinutes(4));
        assertThat(change(padding, cheaper).errorCode()).isEqualTo("INVALID_STATE");

        endedAgo(broadcast, Duration.ofMinutes(6));
        Answer answer = change(padding, cheaper);
        assertThat(answer.status()).isEqualTo(200);
        assertThat(answer.data().path("priceLocked").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("T-380-3 아직 켜지 않은 방송에 담긴 상품은 가격을 바꿀 수 있다")
    void allowsPriceBeforeBroadcast() {
        scheduleBroadcast();

        assertThat(change(padding, Map.of("price", price(90_000, 85_000))).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("T-380-3 방송이 켜지는 중이면 다 켜질 때까지 기다렸다가 가격을 지킨다")
    void waitsForStartingBroadcast() throws Exception {
        long scheduled = scheduleBroadcast();
        try (var thread = Executors.newSingleThreadExecutor()) {
            Future<Answer> cheaper =
                    new TransactionTemplate(transactions)
                            .execute(starting -> {
                                jdbc.sql(
                                                """
                                                UPDATE broadcasts
                                                SET status = 'LIVE', started_at = now()
                                                WHERE id = :id
                                                """)
                                        .param("id", scheduled)
                                        .update();
                                Future<Answer> asked =
                                        thread.submit(() ->
                                                change(
                                                        padding,
                                                        Map.of("price", price(90_000, 85_000))));
                                assertStillWaiting(asked);
                                return asked;
                            });

            assertThat(cheaper.get().errorCode()).isEqualTo("INVALID_STATE");
        }
        assertUntouched(padding);
    }

    @Test
    @DisplayName("T-380-3 가격을 바꾸는 사이에 새로 만드는 방송은 가격이 저장된 뒤에 만들어진다")
    void newBroadcastWaitsForPrice() throws Exception {
        Map<String, Object> booking =
                Map.of(
                        "title", "겨울 방송",
                        "hostId", padding.companyId(),
                        "productIds", List.of(padding.id()));
        try (var threads = Executors.newFixedThreadPool(2)) {
            List<Future<Answer>> asked =
                    new TransactionTemplate(transactions)
                            .execute(ordering -> {
                                // 누가 이 옵션을 사는 중이라, 가격과 재고를 함께 바꾸는 요청이 가격을 바꾼 채 기다린다.
                                jdbc.sql(
                                                """
                                                SELECT id FROM product_options WHERE id = :id
                                                FOR NO KEY UPDATE
                                                """)
                                        .param("id", padding.optionId())
                                        .query(Long.class)
                                        .single();
                                Future<Answer> expensive =
                                        threads.submit(() ->
                                                change(
                                                        padding,
                                                        Map.of(
                                                                "price", price(90_000, 150_000),
                                                                "stocks", stock(10, 15))));
                                assertStillWaiting(expensive);
                                Future<Answer> booked =
                                        threads.submit(
                                                () -> company.post("/api/broadcasts", booking));
                                assertStillWaiting(booked);
                                return List.of(expensive, booked);
                            });

            assertThat(asked.get(0).get().status()).isEqualTo(200);
            assertThat(asked.get(1).get().status()).isEqualTo(201);
        }
        assertThat(priceOf(padding)).isEqualTo(150_000);
    }

    @Test
    @DisplayName("T-380-3 끝난 지 5분이 안 된 방송의 화면에도 바꾼 재고가 간다")
    void reachesBroadcastJustEnded() throws Exception {
        Broadcast justEnded = fixtures.liveBroadcast(Instant.now(), padding);
        endedAgo(justEnded, Duration.ofMinutes(4));
        Broadcast longEnded = fixtures.liveBroadcast(Instant.now(), padding);
        endedAgo(longEnded, Duration.ofMinutes(6));
        var stillBuying = Browser.visit(port).connect().listenBroadcast(justEnded.getId());
        var closed = Browser.visit(port).connect().listenBroadcast(longEnded.getId());

        assertThat(change(padding, Map.of("stocks", stock(10, 0))).status()).isEqualTo(200);

        JsonNode news = stillBuying.poll(2, TimeUnit.SECONDS);
        assertThat(news).as("2초 안에 온 소식").isNotNull();
        assertThat(news.at("/data/stocks/0/stock").asInt(-1)).isZero();
        assertThat(closed).isEmpty();
    }

    @Test
    @DisplayName("T-380-4 가격을 바꿔도 이미 산 주문의 금액은 그대로이고, 옛 가격을 보고 산 사람에게는 다시 묻는다")
    void keepsPastOrders() {
        Browser buyer = Browser.as(port, fixtures.member(Role.BUYER));
        long orderId = order(buyer, 90_000).data().path("orderId").asLong();

        assertThat(change(padding, Map.of("price", price(90_000, 85_000))).status()).isEqualTo(200);

        JsonNode past = buyer.get("/api/orders/" + orderId).data();
        assertThat(past.path("totalAmount").asInt()).isEqualTo(90_000);
        assertThat(order(buyer, 90_000).errorCode()).isEqualTo("PRICE_CHANGED");
        assertThat(order(buyer, 85_000).data().path("totalAmount").asInt()).isEqualTo(85_000);
    }

    @Test
    @DisplayName("T-380-5 10개를 보고 15개로 고치는 사이 3개가 팔렸으면 12개다")
    void keepsWhatWasSoldMeanwhile() {
        sell(3);

        Answer answer = change(padding, Map.of("stocks", stock(10, 15)));

        assertThat(answer.data().at("/options/0/stock").asInt()).isEqualTo(12);
        assertThat(fixtures.stock(padding)).isEqualTo(12);
    }

    @Test
    @DisplayName("T-380-5 줄인 수보다 많이 팔렸으면 0개이고, 0으로 적으면 그사이 늘었어도 0개다")
    void neverBelowZero() {
        sell(8);
        assertThat(change(padding, Map.of("stocks", stock(10, 5))).status()).isEqualTo(200);
        assertThat(fixtures.stock(padding)).isZero();

        change(padding, Map.of("stocks", stock(0, 20)));
        change(padding, Map.of("stocks", stock(5, 0)));
        assertThat(fixtures.stock(padding)).isZero();
    }

    @Test
    @DisplayName("T-380-5 여럿이 사는 동안 재고를 바꿔도 판 수와 남은 수가 맞고, 서로 기다리다 멈추지 않는다")
    void countsRightInCrowd() throws Exception {
        List<Callable<Answer>> taps = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            Browser buyer = Browser.as(port, fixtures.member(Role.BUYER));
            taps.add(() -> order(buyer, 90_000));
        }
        // 기업 쪽 창 다섯 개가 저마다 10개를 보고 한 개씩 늘린다.
        for (int i = 0; i < 5; i++) {
            taps.add(() -> change(padding, Map.of("stocks", stock(10, 11))));
        }
        Collections.shuffle(taps);

        List<Answer> answers = together(taps);

        assertThat(answers).extracting(Answer::status).containsOnly(200, 201, 409);
        long changed = answers.stream().filter(answer -> answer.status() == 200).count();
        long sold = answers.stream().filter(answer -> answer.status() == 201).count();
        assertThat(changed).isEqualTo(5);
        assertThat(sold).isBetween(10L, 15L);
        assertThat(fixtures.stock(padding)).isEqualTo((int) (10 + changed - sold));
    }

    @Test
    @DisplayName("T-380-5 옵션 둘을 함께 사는 동안 둘을 함께 바꿔도 서로 기다리다 멈추지 않는다")
    void neverDeadlocks() throws Exception {
        long large = addOption(1000);
        jdbc.sql("UPDATE product_options SET stock = 1000 WHERE product_id = :product")
                .param("product", padding.id())
                .update();
        List<Long> both = List.of(padding.optionId(), large);
        Map<String, Object> bought =
                Map.of(
                        "items",
                        both.stream()
                                .map(id ->
                                        Map.of("optionId", id, "quantity", 1, "unitPrice", 90_000))
                                .toList());
        Map<String, Object> more =
                Map.of(
                        "stocks",
                        both.stream()
                                .map(id -> Map.of("optionId", id, "from", 1000, "to", 1001))
                                .toList());
        List<Callable<Answer>> taps = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            Browser buyer = Browser.as(port, fixtures.member(Role.BUYER));
            taps.add(() -> buyer.order(UUID.randomUUID(), bought));
            taps.add(() -> change(padding, more));
        }

        assertThat(together(taps)).extracting(Answer::status).containsOnly(200, 201);
        assertThat(
                        jdbc.sql("SELECT stock FROM product_options WHERE product_id = :product")
                                .param("product", padding.id())
                                .query(Integer.class)
                                .list())
                .containsOnly(1000);
    }

    @Test
    @DisplayName("T-380-6 같은 요청이 열 번 겹쳐 와도 재고는 한 번만 늘고 기록도 하나다")
    void sameRequestOnce() throws Exception {
        UUID requestId = UUID.randomUUID();
        Map<String, Object> more = Map.of("stocks", stock(10, 15));

        List<Answer> answers =
                together(
                        Collections.nCopies(
                                10, () -> company.patch(requestId, mine(padding), more)));

        assertThat(answers).extracting(Answer::status).containsOnly(200);
        assertThat(fixtures.stock(padding)).isEqualTo(15);
        onlyChange(padding);

        Answer different = company.patch(requestId, mine(padding), Map.of("stocks", stock(15, 20)));
        assertThat(different.errorCode()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
        assertThat(fixtures.stock(padding)).isEqualTo(15);
    }

    @Test
    @DisplayName("T-380-6 다시 온 요청이 옵션을 담은 순서만 달라도 같은 요청으로 본다")
    void sameRequestInOtherOrder() {
        long large = addOption(10);
        Map<String, Object> small = Map.of("optionId", padding.optionId(), "from", 10, "to", 15);
        Map<String, Object> big = Map.of("optionId", large, "from", 10, "to", 0);
        UUID requestId = UUID.randomUUID();

        Answer first =
                company.patch(requestId, mine(padding), Map.of("stocks", List.of(small, big)));
        Answer again =
                company.patch(requestId, mine(padding), Map.of("stocks", List.of(big, small)));

        assertThat(first.status()).isEqualTo(200);
        assertThat(again.status()).isEqualTo(200);
        assertThat(again.data()).isEqualTo(first.data());
        assertThat(fixtures.stock(padding)).isEqualTo(15);
        onlyChange(padding);
    }

    @Test
    @DisplayName("T-380-7 하나라도 잘못되면 가격도 재고도 기록도 남지 않는다")
    void allOrNothing() {
        Product others = fixtures.product(10_000, 10);
        Map<String, Object> newPrice = price(90_000, 85_000);
        List<Map<String, Object>> stocks = stock(10, 15);
        var othersStock = List.of(Map.of("optionId", others.optionId(), "from", 10, "to", 0));

        assertThat(change(padding, Map.of("price", newPrice, "stocks", othersStock)).errorCode())
                .isEqualTo("NOT_FOUND");
        assertThat(
                        change(padding, Map.of("price", price(80_000, 85_000), "stocks", stocks))
                                .errorCode())
                .isEqualTo("PRICE_CHANGED");
        List<Map<String, Object>> wrong =
                List.of(
                        Map.of("price", price(90_000, 0), "stocks", stocks),
                        Map.of("price", price(90_000, 99), "stocks", stocks),
                        Map.of("price", price(90_000, 10_000_001), "stocks", stocks),
                        Map.of("price", newPrice, "stocks", stock(10, -1)),
                        Map.of("price", newPrice, "stocks", stock(10, 100_001)),
                        Map.of("price", newPrice, "stocks", List.of(stocks.get(0), stocks.get(0))),
                        Map.of("price", newPrice, "stocks", Collections.singletonList(null)),
                        Map.of("price", price(-1, -1), "stocks", stocks),
                        Map.of("price", Map.of(), "stocks", stocks),
                        Map.of("price", newPrice, "stocks", List.of(stocks.get(0), Map.of())),
                        Map.of("price", price(90_000, 90_000)),
                        Map.of());
        for (Map<String, Object> asked : wrong) {
            assertThat(change(padding, asked).errorCode())
                    .as("%s", asked)
                    .isEqualTo("VALIDATION_ERROR");
        }
        assertUntouched(padding);
        assertUntouched(others, 10_000);
    }

    @Test
    @DisplayName("T-380-8 이름과 사진, 설명은 보내도 바뀌지 않는다")
    void contentIsLocked() {
        JsonNode before = Browser.visit(port).get("/api/products/" + padding.id()).data();

        change(
                padding,
                Map.of(
                        "name", "다른 이름",
                        "imageUrl", "/other.jpg",
                        "description", "다른 설명",
                        "stocks", stock(10, 15)));

        assertThat(fixtures.stock(padding)).isEqualTo(15);
        // 손님에게 보이는 것 가운데 달라지는 것은 남은 수량뿐이다.
        ((ObjectNode) before.path("options").path(0)).put("stock", 15);
        assertThat(Browser.visit(port).get("/api/products/" + padding.id()).data())
                .isEqualTo(before);
    }

    private record Change(long changedBy, Instant changedAt, String before, String after) {}

    private List<Change> changes(Product product) {
        return jdbc.sql(
                        """
                        SELECT changed_by, changed_at, before::text, after::text
                        FROM product_changes WHERE product_id = :product
                        """)
                .param("product", product.id())
                .query(Change.class)
                .list();
    }

    private Change onlyChange(Product product) {
        List<Change> changes = changes(product);
        assertThat(changes).hasSize(1);
        return changes.getFirst();
    }

    private void assertUntouched(Product product) {
        assertUntouched(product, 90_000);
    }

    private void assertUntouched(Product product, int price) {
        assertThat(priceOf(product)).isEqualTo(price);
        assertThat(fixtures.stock(product)).isEqualTo(10);
        assertThat(changes(product)).isEmpty();
    }

    private int priceOf(Product product) {
        return jdbc.sql("SELECT price FROM products WHERE id = :id")
                .param("id", product.id())
                .query(Integer.class)
                .single();
    }

    private Answer change(Product product, Map<String, Object> asked) {
        return company.patch(UUID.randomUUID(), mine(product), asked);
    }

    private static String mine(Product product) {
        return "/api/products/mine/" + product.id();
    }

    private static Map<String, Object> price(int from, int to) {
        return Map.of("from", from, "to", to);
    }

    private List<Map<String, Object>> stock(int from, int to) {
        return List.of(Map.of("optionId", padding.optionId(), "from", from, "to", to));
    }

    private Answer order(Browser buyer, int unitPrice) {
        return buyer.order(
                UUID.randomUUID(),
                Map.of(
                        "items",
                        List.of(
                                Map.of(
                                        "optionId",
                                        padding.optionId(),
                                        "quantity",
                                        1,
                                        "unitPrice",
                                        unitPrice))));
    }

    private void sell(int quantity) {
        Browser buyer = Browser.as(port, fixtures.member(Role.BUYER));
        Answer sold =
                buyer.order(
                        UUID.randomUUID(),
                        Map.of(
                                "items",
                                List.of(
                                        Map.of(
                                                "optionId", padding.optionId(),
                                                "quantity", quantity,
                                                "unitPrice", padding.price()))));
        assertThat(sold.status()).isEqualTo(201);
    }

    private long addOption(int stock) {
        return jdbc.sql(
                        """
                        INSERT INTO product_options (product_id, color, size, stock)
                        VALUES (:product, '검은색', 'L', :stock) RETURNING id
                        """)
                .param("product", padding.id())
                .param("stock", stock)
                .query(Long.class)
                .single();
    }

    private static void assertStillWaiting(Future<Answer> asked) {
        assertThatThrownBy(() -> asked.get(1, TimeUnit.SECONDS))
                .isInstanceOf(TimeoutException.class);
    }

    /** 이 상품을 담고 아직 켜지 않은 방송. */
    private long scheduleBroadcast() {
        long id =
                fixtures.scheduledBroadcast(padding.companyId(), padding.companyId(), Instant.now())
                        .getId();
        jdbc.sql("INSERT INTO broadcast_products VALUES (:broadcast, :product, 1)")
                .param("broadcast", id)
                .param("product", padding.id())
                .update();
        return id;
    }

    private void endedAgo(Broadcast broadcast, Duration ago) {
        jdbc.sql(
                        """
                        UPDATE broadcasts
                        SET status = 'ENDED', end_reason = 'HOST',
                            started_at = now() - interval '1 hour',
                            ended_at = now() - make_interval(secs => :seconds)
                        WHERE id = :id
                        """)
                .param("seconds", ago.toSeconds())
                .param("id", broadcast.getId())
                .update();
    }

    private static List<Answer> together(List<Callable<Answer>> taps) throws Exception {
        try (var threads = Executors.newFixedThreadPool(taps.size())) {
            List<Answer> answers = new ArrayList<>();
            for (Future<Answer> result : threads.invokeAll(taps)) {
                answers.add(result.get());
            }
            return answers;
        }
    }
}
