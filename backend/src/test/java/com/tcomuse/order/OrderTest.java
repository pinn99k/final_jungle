package com.tcomuse.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tcomuse.auth.Role;
import com.tcomuse.broadcast.Broadcast;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class OrderTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private DataSource dataSource;

    private long buyerId;
    private Browser buyer;

    @BeforeEach
    void setUp() {
        buyerId = fixtures.member(Role.BUYER);
        buyer = Browser.as(port, buyerId);
    }

    @Test
    @DisplayName("T-100 마지막 하나를 백 명이 함께 사도 한 명만 산다")
    void lastOne() throws Exception {
        Product product = fixtures.product(120_000, 1);

        List<Answer> answers = together(hundredBuyers(product));

        assertThat(answers).filteredOn(answer -> answer.status() == 201).hasSize(1);
        assertThat(answers)
                .filteredOn(answer -> answer.status() != 201)
                .hasSize(99)
                .allMatch(answer -> answer.status() == 409)
                .allMatch(answer -> answer.errorCode().equals("OUT_OF_STOCK"));
        assertThat(fixtures.stock(product)).isZero();
        assertThat(fixtures.orders(product)).isEqualTo(1);
    }

    @Test
    @DisplayName("T-100 서른 개를 백 명이 함께 사면 서른 명이 산다")
    void exactlyAsManyAsStock() throws Exception {
        Product product = fixtures.product(120_000, 30);

        List<Answer> answers = together(hundredBuyers(product));

        assertThat(answers).filteredOn(answer -> answer.status() == 201).hasSize(30);
        assertThat(fixtures.stock(product)).isZero();
        assertThat(fixtures.orders(product)).isEqualTo(30);
    }

    @Test
    @DisplayName("T-101 같은 구매가 한꺼번에 열 번 와도 주문은 하나고 같은 답이 온다")
    void sameRequestTenTimes() throws Exception {
        Product product = fixtures.product(90_000, 5);
        UUID requestId = UUID.randomUUID();
        List<Callable<Answer>> taps = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            taps.add(() -> buyer.order(requestId, buy(null, product, 1)));
        }

        List<Answer> answers = together(taps);

        assertThat(answers).allMatch(answer -> answer.status() == 201);
        assertThat(answers.stream().map(Answer::data).distinct()).hasSize(1);
        assertThat(fixtures.orders(product)).isEqualTo(1);
        assertThat(fixtures.stock(product)).isEqualTo(4);
    }

    @Test
    @DisplayName("T-101 답을 못 받아 다시 보내면, 그사이 다 팔리고 가격이 바뀌었어도 처음의 답이 온다")
    void retryAfterSoldOut() {
        Product product = fixtures.product(90_000, 1);
        UUID requestId = UUID.randomUUID();
        Answer first = buyer.order(requestId, buy(null, product, 1));
        fixtures.changePrice(product, 95_000);

        Answer retry = buyer.order(requestId, buy(null, product, 1));

        assertThat(retry.status()).isEqualTo(201);
        assertThat(retry.data()).isEqualTo(first.data());
        assertThat(fixtures.orders(product)).isEqualTo(1);
    }

    /** 앞의 요청이 재고를 기다리는 사이에 가격을 바꾸고 같은 요청을 또 보낸다. */
    @Test
    @DisplayName("T-205-20 처리되는 중인 주문을 다시 보내면, 그사이 가격이 바뀌었어도 '주문하지 않았다'고 답하지 않는다")
    void retryWhileStillOrdering() throws Exception {
        Product product = fixtures.product(90_000, 5);
        UUID requestId = UUID.randomUUID();
        Map<String, Object> body = buy(null, product, 1);

        try (var threads = Executors.newFixedThreadPool(2);
                Connection holder = holdStockOf(product)) {
            Future<Answer> first = threads.submit(() -> buyer.order(requestId, body));
            waitingToTakeStock();
            fixtures.changePrice(product, 95_000);
            Future<Answer> retry = threads.submit(() -> buyer.order(requestId, body));
            // 기다리지 않는 서버라면 이 안에 거절한다.
            assertThatThrownBy(() -> retry.get(1, TimeUnit.SECONDS))
                    .isInstanceOf(TimeoutException.class);
            holder.rollback();

            assertThat(first.get().status()).isEqualTo(201);
            assertThat(retry.get().status()).isEqualTo(201);
            assertThat(retry.get().data()).isEqualTo(first.get().data());
        }
        assertThat(ordersOf(buyerId)).isEqualTo(1);
        assertThat(fixtures.stock(product)).isEqualTo(4);
    }

    @Test
    @DisplayName("T-101 같은 번호로 다른 것을 사면 거절하고, 다른 사람이 같은 번호를 쓰면 따로 산다")
    void sameNumber() {
        Product product = fixtures.product(90_000, 5);
        UUID requestId = UUID.randomUUID();
        buyer.order(requestId, buy(null, product, 1));

        Answer other = buyer.order(requestId, buy(null, product, 2));
        Browser another = Browser.as(port, fixtures.member(Role.BUYER));
        Answer anothers = another.order(requestId, buy(null, product, 1));

        assertThat(other.status()).isEqualTo(409);
        assertThat(other.errorCode()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
        assertThat(anothers.status()).isEqualTo(201);
        assertThat(fixtures.stock(product)).isEqualTo(3);
    }

    @Test
    @DisplayName("T-102 본 가격과 달라졌으면 사지지 않고, 새 가격으로 다시 누르면 산다")
    void priceChanged() {
        Product product = fixtures.product(90_000, 5);
        fixtures.changePrice(product, 95_000);

        Answer old = buyer.order(UUID.randomUUID(), buy(null, product, 1));

        assertThat(old.status()).isEqualTo(409);
        assertThat(old.errorCode()).isEqualTo("PRICE_CHANGED");
        assertThat(fixtures.stock(product)).isEqualTo(5);
        assertThat(fixtures.orders(product)).isZero();

        Product now = new Product(product.id(), product.optionId(), 95_000, product.companyId());
        Answer again = buyer.order(UUID.randomUUID(), buy(null, now, 2));

        assertThat(again.status()).isEqualTo(201);
        assertThat(again.data().path("totalAmount").asInt()).isEqualTo(190_000);
    }

    @Test
    @DisplayName("T-103 두 상품을 서로 다른 순서로 함께 사도 멈추지 않고, 하나라도 모자라면 아무것도 사지지 않는다")
    void twoProducts() throws Exception {
        Product knit = fixtures.product(39_000, 100);
        Product coat = fixtures.product(120_000, 5);
        List<Callable<Answer>> taps = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            List<Map<String, Object>> items =
                    i % 2 == 0
                            ? List.of(item(knit, 1), item(coat, 1))
                            : List.of(item(coat, 1), item(knit, 1));
            taps.add(() -> buyer.order(UUID.randomUUID(), Map.of("items", items)));
        }

        List<Answer> answers = together(taps);

        assertThat(answers).filteredOn(answer -> answer.status() == 201).hasSize(5);
        assertThat(answers)
                .filteredOn(answer -> answer.status() != 201)
                .allMatch(answer -> answer.errorCode().equals("OUT_OF_STOCK"));
        assertThat(fixtures.stock(coat)).isZero();
        assertThat(fixtures.stock(knit)).isEqualTo(95);
    }

    /** 첫 상품의 재고를 줄이고 둘째 상품을 기다리게 한 뒤, 그 주문의 DB 연결을 끊는다. DB가 보기에는 서버가 죽은 것과 같다. */
    @Test
    @DisplayName("T-104 재고를 줄인 뒤 저장이 끝나기 전에 끊기면 모두 되돌아가고, 같은 번호로 다시 살 수 있다")
    void diesHalfway() throws Exception {
        Product first = fixtures.product(39_000, 5);
        Product second = fixtures.product(120_000, 5);
        UUID requestId = UUID.randomUUID();
        Map<String, Object> body = Map.of("items", List.of(item(first, 1), item(second, 1)));

        try (var threads = Executors.newSingleThreadExecutor();
                Connection holder = holdStockOf(second)) {
            Future<Answer> answer = threads.submit(() -> buyer.order(requestId, body));
            jdbc.sql("SELECT pg_terminate_backend(:pid)")
                    .param("pid", waitingToTakeStock())
                    .query(Boolean.class)
                    .single();
            assertThat(answer.get().status()).isEqualTo(500);
            holder.rollback();
        }

        assertThat(fixtures.stock(first)).isEqualTo(5);
        assertThat(fixtures.stock(second)).isEqualTo(5);
        assertThat(ordersOf(buyerId)).isZero();

        assertThat(buyer.order(requestId, body).status()).isEqualTo(201);
        assertThat(fixtures.stock(first)).isEqualTo(4);
        assertThat(fixtures.stock(second)).isEqualTo(4);
        assertThat(ordersOf(buyerId)).isEqualTo(1);
    }

    @Test
    @DisplayName("T-105 방송에서 사면 방송과 방송 시각이, 그 밖에서 사면 빈칸이 남는다")
    void remembersBroadcast() {
        Product product = fixtures.product(90_000, 5);
        Broadcast broadcast =
                fixtures.liveBroadcast(Instant.now().minus(Duration.ofMinutes(5)), product);

        Answer inBroadcast = buyer.order(UUID.randomUUID(), buy(broadcast.getId(), product, 1));
        Answer outside = buyer.order(UUID.randomUUID(), buy(null, product, 1));
        fixtures.changePrice(product, 95_000);

        Map<String, Object> saved = saved(inBroadcast);
        assertThat(saved.get("broadcast_id")).isEqualTo(broadcast.getId());
        assertThat((Long) saved.get("offset_ms")).isBetween(300_000L, 330_000L);
        // 상품 가격이 바뀌어도 산 가격은 그대로다.
        assertThat(saved.get("unit_price")).isEqualTo(90_000);
        assertThat(saved.get("product_name")).isEqualTo("시험 상품");
        assertThat(saved(outside).get("broadcast_id")).isNull();
        assertThat(saved(outside).get("offset_ms")).isNull();
    }

    @Test
    @DisplayName("T-105 켜지 않은 방송이나 방송에 없는 상품으로는 살 수 없고, 방금 끝난 방송에서는 살 수 있다")
    void whichBroadcast() {
        Product shown = fixtures.product(90_000, 5);
        Product elsewhere = fixtures.product(90_000, 5);
        Broadcast live = fixtures.liveBroadcast(Instant.now(), shown);
        Broadcast scheduled =
                fixtures.scheduledBroadcast(
                        shown.companyId(), fixtures.member(Role.SHOWHOST), Instant.now());

        assertThat(buyer.order(UUID.randomUUID(), buy(scheduled.getId(), shown, 1)).errorCode())
                .isEqualTo("INVALID_STATE");
        assertThat(buyer.order(UUID.randomUUID(), buy(live.getId(), elsewhere, 1)).status())
                .isEqualTo(404);
        assertThat(buyer.order(UUID.randomUUID(), buy(999_999_999L, shown, 1)).status())
                .isEqualTo(404);
        assertThat(fixtures.stock(shown)).isEqualTo(5);

        jdbc.sql(
                        """
                        UPDATE broadcasts SET status = 'ENDED', ended_at = started_at, end_reason = 'HOST'
                        WHERE id = :id
                        """)
                .param("id", live.getId())
                .update();
        assertThat(buyer.order(UUID.randomUUID(), buy(live.getId(), shown, 1)).status())
                .isEqualTo(201);
    }

    @Test
    @DisplayName("T-132 방송이 끝난 뒤 5분까지만 그 방송으로 산다")
    void fiveMinutesAfterEnd() {
        Product product = fixtures.product(90_000, 5);
        Broadcast broadcast =
                fixtures.liveBroadcast(Instant.now().minus(Duration.ofMinutes(30)), product);
        UUID inTime = UUID.randomUUID();

        endedAgo(broadcast, Duration.ofSeconds(290));
        Answer bought = buyer.order(inTime, buy(broadcast.getId(), product, 1));
        endedAgo(broadcast, Duration.ofSeconds(301));
        Answer late = buyer.order(UUID.randomUUID(), buy(broadcast.getId(), product, 1));
        Answer retry = buyer.order(inTime, buy(broadcast.getId(), product, 1));

        assertThat(bought.status()).isEqualTo(201);
        assertThat(late.status()).isEqualTo(409);
        assertThat(late.errorCode()).isEqualTo("INVALID_STATE");
        // 제때 산 사람이 답을 못 받아 다시 보냈으면, 5분이 지났어도 처음의 답을 준다.
        assertThat(retry.status()).isEqualTo(201);
        assertThat(retry.data()).isEqualTo(bought.data());
        assertThat(fixtures.stock(product)).isEqualTo(4);
        assertThat(fixtures.orders(product)).isEqualTo(1);
        // 방송과 상관없이 사는 것은 막지 않는다.
        assertThat(buyer.order(UUID.randomUUID(), buy(null, product, 1)).status()).isEqualTo(201);
    }

    @Test
    @DisplayName("T-106 수량과 상품이 이상하면 사지지 않는다")
    void rejectsStrangeValues() {
        Product product = fixtures.product(90_000, 5);

        for (Object body :
                List.of(
                        buy(null, product, 0),
                        buy(null, product, -1),
                        buy(null, product, 100),
                        Map.of("items", List.of(Map.of("optionId", product.optionId()))),
                        Map.of("items", List.of(item(product, 1), item(product, 1))),
                        Map.of("items", List.of()),
                        Map.of())) {
            assertThat(buyer.order(UUID.randomUUID(), body).status()).as("%s", body).isEqualTo(400);
        }
        assertThat(buyer.post("/api/orders", buy(null, product, 1)).status())
                .as("요청 번호가 없을 때")
                .isEqualTo(400);
        Product nothing = new Product(0, 999_999_999, 1, 0);
        assertThat(buyer.order(UUID.randomUUID(), buy(null, nothing, 1)).status()).isEqualTo(404);
        assertThat(fixtures.stock(product)).isEqualTo(5);
        assertThat(ordersOf(buyerId)).isZero();
    }

    @Test
    @DisplayName("T-106 로그인한 소비자만 산다")
    void onlyBuyers() {
        Product product = fixtures.product(90_000, 5);

        assertThat(Browser.visit(port).order(UUID.randomUUID(), buy(null, product, 1)).status())
                .isEqualTo(401);
        for (Role role : List.of(Role.SHOWHOST, Role.COMPANY, Role.ADMIN)) {
            Browser other = Browser.as(port, fixtures.member(role));
            assertThat(other.order(UUID.randomUUID(), buy(null, product, 1)).status())
                    .as("%s", role)
                    .isEqualTo(403);
        }
        assertThat(fixtures.stock(product)).isEqualTo(5);
    }

    private void endedAgo(Broadcast broadcast, Duration ago) {
        jdbc.sql(
                        """
                        UPDATE broadcasts SET status = 'ENDED', ended_at = :at, end_reason = 'HOST'
                        WHERE id = :id
                        """)
                .param("at", Timestamp.from(Instant.now().minus(ago)))
                .param("id", broadcast.getId())
                .update();
    }

    /** 저마다 다른 사람 백 명. 누르는 순간만 겹치도록 로그인은 미리 해 둔다. */
    private List<Callable<Answer>> hundredBuyers(Product product) {
        List<Callable<Answer>> taps = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            Browser someone = Browser.as(port, fixtures.member(Role.BUYER));
            taps.add(() -> someone.order(UUID.randomUUID(), buy(null, product, 1)));
        }
        return taps;
    }

    /** 돌려준 연결을 되돌리거나 닫을 때까지 이 상품을 사는 사람이 기다린다. */
    private Connection holdStockOf(Product product) throws SQLException {
        Connection holder = dataSource.getConnection();
        holder.setAutoCommit(false);
        try (var lock = holder.createStatement()) {
            // 주문 상품을 적는 것은 막지 않고, 재고를 줄이는 것만 기다리게 하는 잠금이다.
            lock.execute(
                    "SELECT 1 FROM product_options WHERE id = %d FOR NO KEY UPDATE"
                            .formatted(product.optionId()));
        }
        return holder;
    }

    private int waitingToTakeStock() throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            Optional<Integer> pid =
                    jdbc.sql(
                                    """
                                    SELECT pid FROM pg_stat_activity
                                    WHERE wait_event_type = 'Lock'
                                      AND query LIKE 'UPDATE product_options%'
                                    """)
                            .query(Integer.class)
                            .optional();
            if (pid.isPresent()) {
                return pid.get();
            }
            Thread.sleep(100);
        }
        throw new AssertionError("재고를 기다리는 주문이 없습니다.");
    }

    private int ordersOf(long memberId) {
        return jdbc.sql("SELECT count(*) FROM orders WHERE buyer_id = :id")
                .param("id", memberId)
                .query(Integer.class)
                .single();
    }

    private Map<String, Object> saved(Answer answer) {
        return jdbc.sql(
                        """
                        SELECT o.broadcast_id, o.offset_ms, i.product_name, i.unit_price
                        FROM orders o JOIN order_items i ON i.order_id = o.id WHERE o.id = :id
                        """)
                .param("id", answer.data().path("orderId").asLong())
                .query()
                .singleRow();
    }

    private static Map<String, Object> buy(Long broadcastId, Product product, int quantity) {
        Map<String, Object> body = new HashMap<>();
        body.put("broadcastId", broadcastId);
        body.put("items", List.of(item(product, quantity)));
        return body;
    }

    private static Map<String, Object> item(Product product, int quantity) {
        return Map.of(
                "optionId", product.optionId(), "quantity", quantity, "unitPrice", product.price());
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
