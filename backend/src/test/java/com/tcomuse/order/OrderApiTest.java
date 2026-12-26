package com.tcomuse.order;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Broadcast;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

@IntegrationTest
class OrderApiTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;

    private Browser buyer;

    @BeforeEach
    void setUp() {
        buyer = Browser.login(port, Browser.BUYER);
    }

    @Test
    @DisplayName("T-02 같은 구매가 한꺼번에 열 번 와도 주문은 하나고 같은 답이 온다")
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
    @DisplayName("T-02 답을 못 받아 다시 보내면, 그사이 다 팔리고 가격이 바뀌었어도 처음의 답이 온다")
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

    @Test
    @DisplayName("T-02 같은 번호로 다른 것을 사려 하면 거절한다")
    void sameKeyDifferentContent() {
        Product product = fixtures.product(90_000, 5);
        UUID requestId = UUID.randomUUID();
        buyer.order(requestId, buy(null, product, 1));

        Answer other = buyer.order(requestId, buy(null, product, 2));

        assertThat(other.status()).isEqualTo(409);
        assertThat(other.errorCode()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
        assertThat(fixtures.stock(product)).isEqualTo(4);
    }

    @Test
    @DisplayName("T-03 마지막 하나를 백 번 함께 사도 한 번만 팔린다")
    void lastOne() throws Exception {
        Product product = fixtures.product(120_000, 1);
        List<Callable<Answer>> taps = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            taps.add(() -> buyer.order(UUID.randomUUID(), buy(null, product, 1)));
        }

        List<Answer> answers = together(taps);

        assertThat(answers.stream().filter(answer -> answer.status() == 201)).hasSize(1);
        assertThat(answers.stream().filter(answer -> answer.status() != 201))
                .hasSize(99)
                .allMatch(answer -> answer.errorCode().equals("OUT_OF_STOCK"));
        assertThat(fixtures.stock(product)).isZero();
        assertThat(fixtures.orders(product)).isEqualTo(1);
    }

    @Test
    @DisplayName("T-03 두 상품을 서로 다른 순서로 함께 사도 멈추지 않고, 하나라도 모자라면 아무것도 사지지 않는다")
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

        assertThat(answers.stream().filter(answer -> answer.status() == 201)).hasSize(5);
        assertThat(fixtures.stock(coat)).isZero();
        assertThat(fixtures.stock(knit)).isEqualTo(95);
    }

    @Test
    @DisplayName("T-04 보던 가격과 달라졌으면 사지 않고 알려 준다")
    void priceChanged() {
        Product product = fixtures.product(90_000, 5);
        fixtures.changePrice(product, 95_000);

        Answer answer = buyer.order(UUID.randomUUID(), buy(null, product, 1));

        assertThat(answer.status()).isEqualTo(409);
        assertThat(answer.errorCode()).isEqualTo("PRICE_CHANGED");
        assertThat(fixtures.stock(product)).isEqualTo(5);
        assertThat(fixtures.orders(product)).isZero();
    }

    @Test
    @DisplayName("T-04 수량과 상품이 이상하면 사지지 않는다")
    void rejectsStrangeValues() {
        Product product = fixtures.product(90_000, 5);
        List<Object> items = List.of(item(product, 1), item(product, 1));

        for (Object body :
                List.of(
                        buy(null, product, 0),
                        buy(null, product, -1),
                        buy(null, product, 100),
                        Map.of("items", List.of()),
                        Map.of("items", items),
                        Map.of())) {
            Answer answer = buyer.order(UUID.randomUUID(), body);
            assertThat(answer.status()).as("%s", body).isEqualTo(400);
        }
        assertThat(buyer.post("/api/orders", buy(null, product, 1)).status())
                .as("요청 번호가 없을 때")
                .isEqualTo(400);
        Product nothing = new Product(0, 999_999_999, 1);
        assertThat(buyer.order(UUID.randomUUID(), buy(null, nothing, 1)).status()).isEqualTo(404);
        assertThat(fixtures.stock(product)).isEqualTo(5);
    }

    @Test
    @DisplayName("T-04 방송에 없는 상품이나 켜지 않은 방송으로는 살 수 없고, 방금 끝난 방송에서는 살 수 있다")
    void orderFromBroadcast() {
        Product shown = fixtures.product(90_000, 5);
        Product elsewhere = fixtures.product(90_000, 5);
        Broadcast broadcast = fixtures.broadcast(shown);
        String path = "/api/broadcasts/" + broadcast.id();
        Browser host = Browser.login(port, Browser.HOST);

        assertThat(buyer.order(UUID.randomUUID(), buy(broadcast.id(), shown, 1)).errorCode())
                .isEqualTo("INVALID_STATE");
        host.post(path + "/start");
        assertThat(buyer.order(UUID.randomUUID(), buy(broadcast.id(), elsewhere, 1)).status())
                .isEqualTo(404);
        host.post(path + "/end");
        assertThat(buyer.order(UUID.randomUUID(), buy(broadcast.id(), shown, 1)).status())
                .isEqualTo(201);
        assertThat(host.get(path + "/report").data().path("salesAmount").asInt()).isEqualTo(90_000);
    }

    @Test
    @DisplayName("T-05 로그인한 소비자만 산다")
    void onlyBuyers() {
        Product product = fixtures.product(90_000, 5);

        assertThat(Browser.visit(port).order(UUID.randomUUID(), buy(null, product, 1)).status())
                .isEqualTo(401);
        for (String email : List.of(Browser.HOST, Browser.COMPANY, Browser.ADMIN)) {
            assertThat(
                            Browser.login(port, email)
                                    .order(UUID.randomUUID(), buy(null, product, 1))
                                    .status())
                    .as(email)
                    .isEqualTo(403);
        }
        assertThat(fixtures.stock(product)).isEqualTo(5);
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
            for (var result : threads.invokeAll(taps)) {
                answers.add(result.get());
            }
            return answers;
        }
    }
}
