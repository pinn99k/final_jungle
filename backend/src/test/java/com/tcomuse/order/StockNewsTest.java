package com.tcomuse.order;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.broadcast.Broadcast;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import com.tcomuse.support.LiveSocket;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 여러 화면을 실제로 이어, 누가 샀을 때 남은 수량이 누구에게 몇으로 보이는지 본다. */
@IntegrationTest
class StockNewsTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private OrderStore orders;
    @Autowired private ApplicationEventPublisher events;
    @Autowired private PlatformTransactionManager transactions;

    private Browser buyer;

    @BeforeEach
    void setUp() {
        buyer = buyer();
    }

    @Test
    @DisplayName("T-107 누가 사면 그 상품이 나오는 방송 중인 방송 모두에 2초 안에 지금 재고가 간다")
    void reachesEveryBroadcastOnAir() throws Exception {
        Product padding = fixtures.product(90_000, 5);
        Product other = fixtures.product(padding.companyId(), 39_000, 5);
        Broadcast bought = fixtures.liveBroadcast(Instant.now(), padding);
        Broadcast alsoSelling = fixtures.liveBroadcast(Instant.now(), other, padding);
        Broadcast ended = fixtures.liveBroadcast(Instant.now(), padding);
        end(ended);
        Broadcast scheduled = scheduled(padding);
        Broadcast unrelated = fixtures.liveBroadcast(Instant.now(), other);
        var here = watch(bought);
        var there = watch(alsoSelling);
        var endedInbox = watch(ended);
        var scheduledInbox = watch(scheduled);
        var unrelatedInbox = watch(unrelated);

        assertThat(order(buyer, bought.getId(), padding).status()).isEqualTo(201);
        assertThat(nextStocks(here)).isEqualTo(Map.of(padding.optionId(), 4));
        assertThat(nextStocks(there)).isEqualTo(Map.of(padding.optionId(), 4));

        assertThat(order(buyer, null, padding).status()).isEqualTo(201);
        assertThat(nextStocks(here)).isEqualTo(Map.of(padding.optionId(), 3));
        assertThat(nextStocks(there)).isEqualTo(Map.of(padding.optionId(), 3));

        assertThat(endedInbox).isEmpty();
        assertThat(scheduledInbox).isEmpty();
        assertThat(unrelatedInbox).isEmpty();
    }

    @Test
    @DisplayName("T-107 끝난 방송에서 사면 그 방송에도 간다")
    void reachesEndedBroadcastItWasBoughtIn() throws Exception {
        Product product = fixtures.product(90_000, 5);
        Broadcast live = fixtures.liveBroadcast(Instant.now(), product);
        Broadcast ended = fixtures.liveBroadcast(Instant.now(), product);
        end(ended);
        var onAir = watch(live);
        var after = watch(ended);

        assertThat(order(buyer, ended.getId(), product).status()).isEqualTo(201);

        assertThat(nextStocks(after)).isEqualTo(Map.of(product.optionId(), 4));
        assertThat(nextStocks(onAir)).isEqualTo(Map.of(product.optionId(), 4));
    }

    @Test
    @DisplayName("T-205-7 취소하면 그 상품이 나오는 방송 모두에서 남은 수량이 다시 늘어난다")
    void cancelRaisesItAgain() throws Exception {
        Product product = fixtures.product(90_000, 1);
        Broadcast live = fixtures.liveBroadcast(Instant.now(), product);
        Broadcast ended = fixtures.liveBroadcast(Instant.now(), product);
        end(ended);
        var onAir = watch(live);
        var after = watch(ended);
        long orderId = order(buyer, ended.getId(), product).data().path("orderId").asLong();
        assertThat(nextStocks(onAir)).isEqualTo(Map.of(product.optionId(), 0));
        assertThat(nextStocks(after)).isEqualTo(Map.of(product.optionId(), 0));

        assertThat(buyer.post("/api/orders/" + orderId + "/cancel").status()).isEqualTo(200);

        assertThat(nextStocks(onAir)).isEqualTo(Map.of(product.optionId(), 1));
        assertThat(nextStocks(after)).isEqualTo(Map.of(product.optionId(), 1));
        // 이미 취소한 것을 또 취소하면 바뀐 것이 없어 알리지 않는다.
        buyer.post("/api/orders/" + orderId + "/cancel");
        assertThat(onAir.poll(2, TimeUnit.SECONDS)).isNull();
    }

    @Test
    @DisplayName("T-107 함께 산 두 상품은 소식 하나로 온다")
    void twoProductsInOneNews() throws Exception {
        Product padding = fixtures.product(90_000, 5);
        Product knit = fixtures.product(padding.companyId(), 39_000, 8);
        Broadcast broadcast = fixtures.liveBroadcast(Instant.now(), padding, knit);
        var inbox = watch(broadcast);

        assertThat(order(buyer, broadcast.getId(), padding, knit).status()).isEqualTo(201);

        assertThat(nextStocks(inbox)).isEqualTo(Map.of(padding.optionId(), 4, knit.optionId(), 7));
    }

    @Test
    @DisplayName("T-108 여럿이 한꺼번에 사도 마지막은 0개이고, 사지 못했거나 다시 온 요청은 알리지 않는다")
    void crowd() throws Exception {
        int stock = 30;
        Product product = fixtures.product(90_000, stock);
        Broadcast broadcast = fixtures.liveBroadcast(Instant.now(), product);
        var inbox = watch(broadcast);
        List<UUID> requests = new ArrayList<>();
        List<Browser> crowd = new ArrayList<>();
        List<Callable<Answer>> taps = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            Browser someone = buyer();
            UUID requestId = UUID.randomUUID();
            crowd.add(someone);
            requests.add(requestId);
            taps.add(() -> someone.order(requestId, body(broadcast.getId(), product)));
        }

        List<Answer> answers = together(taps);

        assertThat(answers).filteredOn(answer -> answer.status() == 201).hasSize(stock);
        assertThat(untilQuiet(inbox, product).getLast()).isZero();

        int winner = 0;
        while (answers.get(winner).status() != 201) {
            winner++;
        }
        Answer retry =
                crowd.get(winner).order(requests.get(winner), body(broadcast.getId(), product));
        assertThat(retry.status()).isEqualTo(201);
        assertThat(order(buyer, broadcast.getId(), product).errorCode()).isEqualTo("OUT_OF_STOCK");
        assertThat(inbox.poll(2, TimeUnit.SECONDS)).isNull();
    }

    @Test
    @DisplayName("T-108 이어서 팔려도 주문마다 보내지 않고 1초에 한 번만 보낸다")
    void oncePerSecond() throws Exception {
        Product product = fixtures.product(90_000, 20);
        Broadcast broadcast = fixtures.liveBroadcast(Instant.now(), product);
        var inbox = watch(broadcast);

        Instant start = Instant.now();
        for (int i = 0; i < 10; i++) {
            assertThat(order(buyer, broadcast.getId(), product).status()).isEqualTo(201);
            LiveSocket.pause(150);
        }
        long seconds = Duration.between(start, Instant.now()).toSeconds();

        List<Integer> news = untilQuiet(inbox, product);
        assertThat(news.getLast()).isEqualTo(10);
        // 첫 차례와 마지막 차례가 앞뒤로 하나씩 더 붙을 수 있다.
        assertThat(news).hasSizeLessThanOrEqualTo((int) seconds + 2);
    }

    @Test
    @DisplayName("T-109 저장이 늦어져도 줄이기 전의 재고를 보내지 않고, 저장된 뒤에 보낸다")
    void waitsForCommit() throws Exception {
        Product product = fixtures.product(90_000, 5);
        var inbox = watch(fixtures.liveBroadcast(Instant.now(), product));

        JsonNode beforeCommit =
                new TransactionTemplate(transactions)
                        .execute(status -> {
                            orders.takeStock(product.optionId(), 1);
                            events.publishEvent(
                                    new StocksChanged(null, List.of(product.optionId())));
                            // 1초마다 보내므로 한 차례가 지나갈 만큼 기다린다.
                            LiveSocket.pause(1_500);
                            return inbox.poll();
                        });

        assertThat(beforeCommit).isNull();
        assertThat(nextStocks(inbox)).isEqualTo(Map.of(product.optionId(), 4));
    }

    private Browser buyer() {
        return Browser.as(port, fixtures.member(Role.BUYER));
    }

    /** 로그인하지 않은 시청자. */
    private BlockingQueue<JsonNode> watch(Broadcast broadcast) {
        return Browser.visit(port).connect().listenBroadcast(broadcast.getId());
    }

    private Broadcast scheduled(Product product) {
        Broadcast broadcast =
                fixtures.scheduledBroadcast(
                        product.companyId(), fixtures.member(Role.SHOWHOST), Instant.now());
        jdbc.sql("INSERT INTO broadcast_products VALUES (:broadcast, :product, 1)")
                .param("broadcast", broadcast.getId())
                .param("product", product.id())
                .update();
        return broadcast;
    }

    private void end(Broadcast broadcast) {
        jdbc.sql(
                        """
                        UPDATE broadcasts SET status = 'ENDED', ended_at = started_at, end_reason = 'HOST'
                        WHERE id = :id
                        """)
                .param("id", broadcast.getId())
                .update();
    }

    private static Answer order(Browser browser, Long broadcastId, Product... products) {
        return browser.order(UUID.randomUUID(), body(broadcastId, products));
    }

    private static Map<String, Object> body(Long broadcastId, Product... products) {
        Map<String, Object> body = new HashMap<>();
        body.put("broadcastId", broadcastId);
        body.put(
                "items",
                Arrays.stream(products)
                        .map(product ->
                                Map.of(
                                        "optionId", product.optionId(),
                                        "quantity", 1,
                                        "unitPrice", product.price()))
                        .toList());
        return body;
    }

    private static Map<Long, Integer> nextStocks(BlockingQueue<JsonNode> inbox)
            throws InterruptedException {
        JsonNode message = inbox.poll(2, TimeUnit.SECONDS);
        assertThat(message).as("2초 안에 온 소식").isNotNull();
        return stocks(message);
    }

    /** 2초 동안 조용해질 때까지 온 이 상품의 남은 수량들. */
    private static List<Integer> untilQuiet(BlockingQueue<JsonNode> inbox, Product product)
            throws InterruptedException {
        List<Integer> stocks = new ArrayList<>();
        for (JsonNode message; (message = inbox.poll(2, TimeUnit.SECONDS)) != null; ) {
            stocks.add(stocks(message).get(product.optionId()));
        }
        return stocks;
    }

    /** 옵션 번호마다 남은 수량. */
    private static Map<Long, Integer> stocks(JsonNode message) {
        assertThat(message.path("type").asText()).isEqualTo("STOCK_CHANGED");
        Map<Long, Integer> stocks = new HashMap<>();
        for (JsonNode stock : message.at("/data/stocks")) {
            stocks.put(stock.path("optionId").asLong(), stock.path("stock").asInt());
        }
        return stocks;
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
