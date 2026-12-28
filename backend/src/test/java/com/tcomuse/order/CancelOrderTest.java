package com.tcomuse.order;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

@IntegrationTest
class CancelOrderTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;

    private Browser buyer;

    @BeforeEach
    void setUp() {
        buyer = Browser.as(port, fixtures.member(Role.BUYER));
    }

    @Test
    @DisplayName("T-205-3 취소하면 산 것이 모두 재고로 돌아가고, 주문은 취소한 때와 함께 남는다")
    void returnsEverything() {
        Product padding = fixtures.product(90_000, 5);
        Product knit = fixtures.product(39_000, 8);
        long orderId = order(buyer, item(padding, 2), item(knit, 3));
        assertThat(fixtures.stock(padding)).isEqualTo(3);

        Answer canceled = cancel(buyer, orderId);

        assertThat(canceled.status()).isEqualTo(200);
        assertThat(fixtures.stock(padding)).isEqualTo(5);
        assertThat(fixtures.stock(knit)).isEqualTo(8);
        assertThat(Instant.parse(canceled.data().path("canceledAt").asText()))
                .isBetween(Instant.now().minusSeconds(60), Instant.now());
        assertThat(canceled.data().path("items")).hasSize(2);
        JsonNode mine = buyer.get("/api/orders").data().path("orders");
        assertThat(mine).hasSize(1);
        assertThat(mine.get(0)).isEqualTo(canceled.data());
    }

    @Test
    @DisplayName("T-205-3 취소한 만큼만 다시 팔린다")
    void canBeBoughtAgain() {
        Product last = fixtures.product(120_000, 1);
        long orderId = order(buyer, item(last, 1));
        Browser next = Browser.as(port, fixtures.member(Role.BUYER));
        assertThat(buy(next, UUID.randomUUID(), item(last, 1)).errorCode())
                .isEqualTo("OUT_OF_STOCK");

        cancel(buyer, orderId);

        assertThat(buy(next, UUID.randomUUID(), item(last, 1)).status()).isEqualTo(201);
        assertThat(buy(next, UUID.randomUUID(), item(last, 1)).errorCode())
                .isEqualTo("OUT_OF_STOCK");
    }

    @Test
    @DisplayName("T-205-4 같은 주문을 한꺼번에 스무 번 취소해도 재고는 한 번만 돌아간다")
    void twentyTimesAtOnce() throws Exception {
        Product product = fixtures.product(90_000, 10);
        long orderId = order(buyer, item(product, 3));
        List<Callable<Answer>> taps = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            taps.add(() -> cancel(buyer, orderId));
        }

        List<Answer> answers = together(taps);

        assertThat(answers).allMatch(answer -> answer.status() == 200);
        assertThat(answers.stream().map(Answer::data).distinct()).hasSize(1);
        assertThat(fixtures.stock(product)).isEqualTo(10);
    }

    @Test
    @DisplayName("T-205-4 여럿이 같은 두 상품을 사고 취소하기를 함께 해도 멈추지 않고 재고가 맞는다")
    void buyingAndCancelingTogether() throws Exception {
        Product padding = fixtures.product(90_000, 30);
        Product knit = fixtures.product(39_000, 30);
        List<Long> toCancel = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            toCancel.add(order(buyer, item(knit, 1), item(padding, 1)));
        }
        List<Callable<Answer>> taps = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            long orderId = toCancel.get(i);
            taps.add(() -> cancel(buyer, orderId));
            taps.add(() -> buy(buyer, UUID.randomUUID(), item(knit, 1), item(padding, 1)));
        }

        List<Answer> answers = together(taps);

        assertThat(answers)
                .allMatch(answer ->
                        answer.status() < 300 || answer.errorCode().equals("OUT_OF_STOCK"));
        long bought = answers.stream().filter(answer -> answer.status() == 201).count();
        assertThat(bought).isBetween(10L, 20L);
        assertThat(fixtures.stock(padding)).isEqualTo((int) (30 - bought));
        assertThat(fixtures.stock(knit)).isEqualTo((int) (30 - bought));
    }

    @Test
    @DisplayName("T-205-5 취소한 주문을 같은 번호로 다시 보내면 '주문했다'고 답하지 않고 새로 사지도 않는다")
    void retryAfterCancel() {
        Product product = fixtures.product(90_000, 5);
        UUID requestId = UUID.randomUUID();
        cancel(buyer, orderIdOf(buy(buyer, requestId, item(product, 1))));

        Answer retry = buy(buyer, requestId, item(product, 1));

        assertThat(retry.status()).isEqualTo(409);
        assertThat(retry.errorCode()).isEqualTo("ORDER_CANCELED");
        assertThat(fixtures.stock(product)).isEqualTo(5);
        assertThat(fixtures.orders(product)).isEqualTo(1);
    }

    @Test
    @DisplayName("T-205-6 남의 주문은 없는 주문과 똑같이 답하고 취소되지 않으며, 소비자만 취소한다")
    void onlyMine() {
        Product product = fixtures.product(90_000, 5);
        long orderId = order(buyer, item(product, 1));
        Browser other = Browser.as(port, fixtures.member(Role.BUYER));

        Answer others = cancel(other, orderId);

        assertThat(others.status()).isEqualTo(404);
        assertThat(others.body()).isEqualTo(cancel(other, 999_999_999).body());
        assertThat(cancel(Browser.visit(port), orderId).status()).isEqualTo(401);
        for (Role role : List.of(Role.SHOWHOST, Role.COMPANY, Role.ADMIN)) {
            assertThat(cancel(Browser.as(port, fixtures.member(role)), orderId).status())
                    .as("%s", role)
                    .isEqualTo(403);
        }
        assertThat(fixtures.stock(product)).isEqualTo(4);
        assertThat(buyer.get("/api/orders/" + orderId).data().path("canceledAt").isNull()).isTrue();
    }

    private static Answer cancel(Browser browser, long orderId) {
        return browser.post("/api/orders/" + orderId + "/cancel");
    }

    @SafeVarargs
    private static Answer buy(Browser browser, UUID requestId, Map<String, Object>... items) {
        return browser.order(requestId, Map.of("items", List.of(items)));
    }

    @SafeVarargs
    private static long order(Browser browser, Map<String, Object>... items) {
        return orderIdOf(buy(browser, UUID.randomUUID(), items));
    }

    private static long orderIdOf(Answer answer) {
        assertThat(answer.status()).isEqualTo(201);
        return answer.data().path("orderId").asLong();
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
