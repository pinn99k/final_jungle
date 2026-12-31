package com.tcomuse.order;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
import java.util.concurrent.atomic.AtomicInteger;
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
    @DisplayName("T-205-29 고른 상품을 고른 수만큼만 취소하고, 그만큼만 재고와 금액이 돌아간다")
    void onlyWhatWasChosen() {
        Product padding = fixtures.product(90_000, 5);
        Product knit = fixtures.product(39_000, 8);
        long orderId = order(buyer, item(padding, 2), item(knit, 3));

        UUID requestId = UUID.randomUUID();
        List<Map<String, Object>> two = of(orderId, 1, 2);
        Answer canceled = cancel(buyer, orderId, requestId, two);

        assertThat(canceled.status()).isEqualTo(200);
        assertThat(fixtures.stock(padding)).isEqualTo(3);
        assertThat(fixtures.stock(knit)).isEqualTo(7);
        JsonNode order = canceled.data();
        assertThat(order.path("totalAmount").asInt()).isEqualTo(297_000);
        assertThat(order.path("canceledAmount").asInt()).isEqualTo(78_000);
        assertThat(order.at("/items/0/canceledQuantity").asInt()).isZero();
        assertThat(order.at("/items/1/quantity").asInt()).isEqualTo(3);
        assertThat(order.at("/items/1/canceledQuantity").asInt()).isEqualTo(2);
        assertThat(Instant.parse(order.path("canceledAt").asText()))
                .isBetween(Instant.now().minusSeconds(60), Instant.now());
        assertThat(buyer.get("/api/orders").data().at("/orders/0")).isEqualTo(order);
        // 답을 못 받아 다시 보내도 같은 답이다.
        assertThat(cancel(buyer, orderId, requestId, two).data()).isEqualTo(order);

        JsonNode rest = buyer.cancelAll(orderId).data();

        assertThat(rest.path("canceledAmount").asInt()).isEqualTo(297_000);
        assertThat(Instant.parse(rest.path("canceledAt").asText()))
                .isAfter(Instant.parse(order.path("canceledAt").asText()));
        assertThat(rest.path("totalAmount").asInt()).isEqualTo(297_000);
        assertThat(fixtures.stock(padding)).isEqualTo(5);
        assertThat(fixtures.stock(knit)).isEqualTo(8);
    }

    @Test
    @DisplayName("T-205-29 취소한 만큼만 다시 팔린다")
    void canBeBoughtAgain() {
        Product last = fixtures.product(120_000, 1);
        long orderId = order(buyer, item(last, 1));
        Browser next = Browser.as(port, fixtures.member(Role.BUYER));
        assertThat(buy(next, UUID.randomUUID(), item(last, 1)).errorCode())
                .isEqualTo("OUT_OF_STOCK");

        buyer.cancelAll(orderId);

        assertThat(buy(next, UUID.randomUUID(), item(last, 1)).status()).isEqualTo(201);
        assertThat(buy(next, UUID.randomUUID(), item(last, 1)).errorCode())
                .isEqualTo("OUT_OF_STOCK");
    }

    @Test
    @DisplayName("T-205-30 셋 중 하나를 취소하는 같은 요청이 한꺼번에 스무 번 와도 하나만 취소된다")
    void twentyTimesAtOnce() throws Exception {
        Product product = fixtures.product(90_000, 10);
        long orderId = order(buyer, item(product, 3));
        UUID requestId = UUID.randomUUID();
        List<Map<String, Object>> one = of(orderId, 0, 1);

        List<Answer> answers = together(20, () -> cancel(buyer, orderId, requestId, one));

        assertThat(answers).allMatch(answer -> answer.status() == 200);
        // 토스에는 한 요청만 환불을 부탁한다. 그 답이 오기 전에 답한 것은 돌려받을 돈만 다르다.
        assertThat(answers.stream().map(CancelOrderTest::withoutRefunding).distinct()).hasSize(1);
        assertThat(buyer.get("/api/orders/" + orderId).data().path("refundingAmount").asInt(-1))
                .isZero();
        assertThat(fixtures.stock(product)).isEqualTo(8);
    }

    private static JsonNode withoutRefunding(Answer answer) {
        ObjectNode order = answer.data().deepCopy();
        order.remove("refundingAmount");
        return order;
    }

    @Test
    @DisplayName("T-205-30 창 스무 개에서 저마다 하나씩 취소해도 산 수보다 많이 취소되지 않는다")
    void neverMoreThanBought() throws Exception {
        Product padding = fixtures.product(90_000, 10);
        Product knit = fixtures.product(39_000, 30);
        long orderId = order(buyer, item(padding, 3), item(knit, 20));
        List<Map<String, Object>> oneEach = new ArrayList<>(of(orderId, 0, 1));
        oneEach.addAll(of(orderId, 1, 1));
        AtomicInteger turn = new AtomicInteger();

        // 절반은 거꾸로 적어 보낸다. 주문을 먼저 잠그지 않으면 두 상품을 하나씩 잡고 서로 기다린다.
        List<Answer> answers =
                together(
                        20,
                        () ->
                                cancel(
                                        buyer,
                                        orderId,
                                        UUID.randomUUID(),
                                        turn.getAndIncrement() % 2 == 0
                                                ? oneEach
                                                : oneEach.reversed()));

        assertThat(answers).filteredOn(answer -> answer.status() == 200).hasSize(3);
        assertThat(answers)
                .filteredOn(answer -> answer.status() != 200)
                .hasSize(17)
                .allMatch(answer -> answer.errorCode().equals("INVALID_STATE"));
        assertThat(fixtures.stock(padding)).isEqualTo(10);
        // 패딩을 취소하지 못한 요청은 니트도 그대로 둔다.
        assertThat(fixtures.stock(knit)).isEqualTo(13);
    }

    @Test
    @DisplayName("T-205-30 여럿이 같은 두 상품을 사고 취소하기를 함께 해도 멈추지 않고 재고가 맞는다")
    void buyingAndCancelingTogether() throws Exception {
        Product padding = fixtures.product(90_000, 30);
        Product knit = fixtures.product(39_000, 30);
        List<Callable<Answer>> taps = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            // 한 사람의 주문은 차례로 처리되니 저마다 다른 사람이 산다.
            Browser someone = Browser.as(port, fixtures.member(Role.BUYER));
            long orderId = order(someone, item(knit, 1), item(padding, 1));
            taps.add(() -> someone.cancelAll(orderId));
            taps.add(() -> buy(someone, UUID.randomUUID(), item(knit, 1), item(padding, 1)));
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
    @DisplayName("T-205-23 취소하는 사이에 내 주문을 읽어도 취소한 금액과 취소한 때가 함께 온다")
    void readingWhileCanceling() throws Exception {
        Product product = fixtures.product(1_000, 90);
        List<Long> orderIds = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            orderIds.add(order(buyer, item(product, 1)));
        }

        try (var threads = Executors.newFixedThreadPool(5)) {
            Future<?> canceling = threads.submit(() -> orderIds.forEach(buyer::cancelAll));
            List<Future<Boolean>> readers = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                readers.add(threads.submit(() -> alwaysMatches(canceling)));
            }
            for (Future<Boolean> reader : readers) {
                assertThat(reader.get()).isTrue();
            }
            canceling.get();
        }
    }

    private boolean alwaysMatches(Future<?> canceling) {
        do {
            for (JsonNode order : buyer.get("/api/orders").data().path("orders")) {
                boolean canceled = order.path("canceledAmount").asInt() > 0;
                if (canceled == order.path("canceledAt").isNull()) {
                    return false;
                }
            }
        } while (!canceling.isDone());
        return true;
    }

    @Test
    @DisplayName("T-205-5 모두 취소한 주문을 같은 번호로 다시 보내면 '주문했다'고 답하지 않고 새로 사지도 않는다")
    void retryAfterCancel() {
        Product product = fixtures.product(90_000, 5);
        UUID requestId = UUID.randomUUID();
        long orderId = orderIdOf(buy(buyer, requestId, item(product, 2)));
        cancel(buyer, orderId, UUID.randomUUID(), of(orderId, 0, 1));
        // 하나라도 남았으면 주문한 것이 맞다.
        assertThat(orderIdOf(buy(buyer, requestId, item(product, 2)))).isEqualTo(orderId);
        buyer.cancelAll(orderId);

        Answer retry = buy(buyer, requestId, item(product, 2));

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
        List<Map<String, Object>> all = of(orderId, 0, 1);
        Browser other = Browser.as(port, fixtures.member(Role.BUYER));

        Answer others = cancel(other, orderId, UUID.randomUUID(), all);

        assertThat(others.status()).isEqualTo(404);
        assertThat(others.body())
                .isEqualTo(cancel(other, 999_999_999, UUID.randomUUID(), all).body());
        assertThat(cancel(Browser.visit(port), orderId, UUID.randomUUID(), all).status())
                .isEqualTo(401);
        for (Role role : List.of(Role.SHOWHOST, Role.COMPANY, Role.ADMIN)) {
            Browser someone = Browser.as(port, fixtures.member(role));
            assertThat(cancel(someone, orderId, UUID.randomUUID(), all).status())
                    .as("%s", role)
                    .isEqualTo(403);
        }
        // 내 주문의 번호에 남의 주문 상품을 적어 보내도 남의 것은 그대로다.
        long mine = order(other, item(product, 1));
        assertThat(cancel(other, mine, UUID.randomUUID(), all).errorCode())
                .isEqualTo("INVALID_STATE");
        assertThat(fixtures.stock(product)).isEqualTo(3);
        assertThat(buyer.get("/api/orders/" + orderId).data().path("canceledAt").isNull()).isTrue();
    }

    @Test
    @DisplayName("T-205-21 이상한 수량이나 이미 쓴 번호로는 취소되지 않는다")
    void rejectsStrangeRequests() {
        Product product = fixtures.product(90_000, 5);
        long orderId = order(buyer, item(product, 2));
        UUID used = UUID.randomUUID();
        cancel(buyer, orderId, used, of(orderId, 0, 1));

        assertThat(cancel(buyer, orderId, used, of(orderId, 0, 2)).errorCode())
                .isEqualTo("IDEMPOTENCY_KEY_REUSED");
        List<Map<String, Object>> twice = new ArrayList<>(of(orderId, 0, 1));
        twice.addAll(of(orderId, 0, 1));
        for (var items : List.of(List.<Map<String, Object>>of(), of(orderId, 0, 0), twice)) {
            Answer answer = cancel(buyer, orderId, UUID.randomUUID(), items);
            assertThat(answer.status()).as("%s", items).isEqualTo(400);
            assertThat(answer.errorCode()).isEqualTo("VALIDATION_ERROR");
        }
        assertThat(buyer.post("/api/orders/" + orderId + "/cancel", Map.of()).status())
                .isEqualTo(400);
        assertThat(fixtures.stock(product)).isEqualTo(4);
    }

    private static Answer cancel(
            Browser browser, long orderId, UUID requestId, List<Map<String, Object>> items) {
        return browser.post(
                requestId, "/api/orders/" + orderId + "/cancel", Map.of("items", items));
    }

    /** 주문의 {@code index}번째 상품을 {@code quantity}개. */
    private List<Map<String, Object>> of(long orderId, int index, int quantity) {
        long itemId =
                buyer.get("/api/orders/" + orderId).data().at("/items/" + index + "/id").asLong();
        return List.of(Map.of("orderItemId", itemId, "quantity", quantity));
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

    private static List<Answer> together(int times, Callable<Answer> tap) throws Exception {
        List<Callable<Answer>> taps = new ArrayList<>();
        for (int i = 0; i < times; i++) {
            taps.add(tap);
        }
        return together(taps);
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
