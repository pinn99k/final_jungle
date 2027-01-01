package com.tcomuse.cart;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.broadcast.Broadcast;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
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
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class CartTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;

    private Browser buyer;

    @BeforeEach
    void setUp() {
        buyer = Browser.as(port, fixtures.member(Role.BUYER));
    }

    @Test
    @DisplayName("T-205-11 담은 것이 다른 기기에서도 지금의 가격, 재고와 함께 보인다")
    void keepsWhatIPut() {
        long memberId = fixtures.member(Role.BUYER);
        Product padding = fixtures.product(90_000, 5);
        add(Browser.as(port, memberId), padding, null, 2);
        fixtures.changePrice(padding, 95_000);

        JsonNode items = items(Browser.as(port, memberId).get("/api/cart"));

        assertThat(items).hasSize(1);
        JsonNode item = items.get(0);
        assertThat(item.path("optionId").asLong()).isEqualTo(padding.optionId());
        assertThat(item.path("productId").asLong()).isEqualTo(padding.id());
        assertThat(item.path("name").asText()).isEqualTo("시험 상품");
        assertThat(item.path("price").asInt()).isEqualTo(95_000);
        assertThat(item.path("stock").asInt()).isEqualTo(5);
        assertThat(item.path("quantity").asInt()).isEqualTo(2);
        assertThat(item.path("broadcast").isNull()).isTrue();
        assertThat(fixtures.stock(padding)).as("담기만 해서는 재고를 잡지 않는다").isEqualTo(5);
    }

    @Test
    @DisplayName("T-205-26 같은 상품도 색과 크기가 다르면 따로 담기고, 고른 것만 재고가 줄어 주문에 그 이름으로 남는다")
    void eachOptionIsItsOwnLine() {
        Product small = fixtures.product(90_000, 5);
        long large =
                jdbc.sql(
                                """
                                INSERT INTO product_options (product_id, color, size, stock)
                                VALUES (:id, '아이보리', 'L', 2) RETURNING id
                                """)
                        .param("id", small.id())
                        .query(Long.class)
                        .single();
        Product largeOne = new Product(small.id(), large, small.price(), small.companyId());
        add(buyer, small, null, 1);

        JsonNode items = items(add(buyer, largeOne, null, 2));

        assertThat(items).hasSize(2);
        assertThat(items.get(0).path("optionName").asText()).isEqualTo("아이보리 / L");
        assertThat(items.get(0).path("stock").asInt()).isEqualTo(2);
        assertThat(items.get(1).path("optionName").isNull()).isTrue();

        assertThat(buyer.put("/api/cart/" + small.optionId(), Map.of("quantity", 3)).status())
                .isEqualTo(200);
        JsonNode left = items(buyer.delete("/api/cart/" + small.optionId()));
        assertThat(left).hasSize(1);
        assertThat(left.get(0).path("optionId").asLong()).isEqualTo(large);
        assertThat(left.get(0).path("quantity").asInt()).isEqualTo(2);
        add(buyer, small, null, 1);

        Answer ordered = buyer.order(UUID.randomUUID(), order(null, item(largeOne, 2)));
        assertThat(ordered.status()).isEqualTo(201);
        assertThat(fixtures.stock(largeOne)).isZero();
        assertThat(fixtures.stock(small)).isEqualTo(5);
        long id = ordered.data().path("orderId").asLong();
        assertThat(buyer.get("/api/orders/" + id).data().at("/items/0/optionName").asText())
                .isEqualTo("아이보리 / L");
        assertThat(items(buyer.get("/api/cart"))).hasSize(1);
    }

    @Test
    @DisplayName("T-205-11 이미 담은 것을 또 담아도 수량이 늘지 않고, 방송에서 담은 것은 그 방송이 남는다")
    void addingTwice() {
        Product product = fixtures.product(90_000, 5);
        Broadcast live = fixtures.liveBroadcast(Instant.now(), product);
        add(buyer, product, live.getId(), 3);

        JsonNode items = items(add(buyer, product, null, 1));

        assertThat(items).hasSize(1);
        assertThat(items.get(0).path("quantity").asInt()).isEqualTo(3);
        assertThat(items.get(0).at("/broadcast/id").asLong()).isEqualTo(live.getId());
        assertThat(items.get(0).at("/broadcast/title").asText()).isEqualTo("시험 방송");
        assertThat(items.get(0).at("/broadcast/onAir").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("T-205-12 수량을 바꾸고, 뺐다가 되돌리면 수량과 방송과 자리가 그대로다")
    void removeAndPutBack() {
        long companyId = fixtures.member(Role.COMPANY);
        Product first = fixtures.product(companyId, 90_000, 5);
        Product second = fixtures.product(companyId, 39_000, 5);
        Product third = fixtures.product(companyId, 10_000, 5);
        Broadcast live = fixtures.liveBroadcast(Instant.now(), first, second, third);
        for (Product product : List.of(third, first, second)) {
            add(buyer, product, live.getId(), 1);
        }
        JsonNode before = items(buyer.put("/api/cart/" + second.optionId(), Map.of("quantity", 4)));
        assertThat(before.get(1).path("quantity").asInt()).isEqualTo(4);

        JsonNode removed = items(buyer.delete("/api/cart/" + second.optionId()));
        JsonNode back = items(add(buyer, second, live.getId(), 4));

        assertThat(removed.findValuesAsText("optionId"))
                .containsExactly("" + third.optionId(), "" + first.optionId());
        assertThat(back).isEqualTo(before);
        assertThat(buyer.delete("/api/cart/" + second.optionId()).status()).isEqualTo(200);
        assertThat(buyer.delete("/api/cart/" + second.optionId()).status())
                .as("두 번 빼도 된다")
                .isEqualTo(200);
        assertThat(buyer.put("/api/cart/" + second.optionId(), Map.of("quantity", 1)).errorCode())
                .isEqualTo("NOT_FOUND");
    }

    @Test
    @DisplayName("T-205-13 끝난 지 5분이 지났거나 그 상품이 나오지 않는 방송은 붙지 않는다")
    void broadcastThatCannotSell() {
        Product product = fixtures.product(90_000, 5);
        Product other = fixtures.product(39_000, 5);
        Broadcast live = fixtures.liveBroadcast(Instant.now(), product);
        add(buyer, product, live.getId(), 1);
        JsonNode wrong = items(add(buyer, other, live.getId(), 1));
        assertThat(broadcastOf(wrong, other).isNull()).isTrue();

        end(live, Duration.ofMinutes(4));
        JsonNode soon = broadcastOf(items(buyer.get("/api/cart")), product);
        assertThat(soon.path("onAir").asBoolean(true)).isFalse();
        assertThat(soon.path("id").asLong()).isEqualTo(live.getId());

        end(live, Duration.ofMinutes(6));
        assertThat(broadcastOf(items(buyer.get("/api/cart")), product).isNull()).isTrue();
    }

    @Test
    @DisplayName("T-205-13 최근 방송의 것부터 이어지고 방송이 없는 것이 맨 뒤다. 다른 방송에서 또 담으면 그 방송으로 옮긴다")
    void groupedByBroadcast() {
        long companyId = fixtures.member(Role.COMPANY);
        Product a = fixtures.product(companyId, 1_000, 5);
        Product b = fixtures.product(companyId, 1_000, 5);
        Product c = fixtures.product(companyId, 1_000, 5);
        Product none = fixtures.product(companyId, 1_000, 5);
        Broadcast older = fixtures.liveBroadcast(Instant.now(), a, c);
        Broadcast newer = fixtures.liveBroadcast(Instant.now(), a, b);
        add(buyer, a, older.getId(), 1);
        add(buyer, b, newer.getId(), 1);
        add(buyer, c, older.getId(), 1);
        assertThat(items(add(buyer, none, null, 1)).findValuesAsText("optionId"))
                .containsExactly(
                        "" + b.optionId(),
                        "" + c.optionId(),
                        "" + a.optionId(),
                        "" + none.optionId());

        JsonNode moved = items(add(buyer, a, newer.getId(), 1));

        assertThat(broadcastOf(moved, a).path("id").asLong()).isEqualTo(newer.getId());
    }

    @Test
    @DisplayName("T-205-13 시작하지 않은 방송은 붙지 않는다")
    void broadcastNotStarted() {
        long companyId = fixtures.member(Role.COMPANY);
        Product product = fixtures.product(companyId, 1_000, 5);
        Broadcast scheduled =
                fixtures.scheduledBroadcast(
                        companyId, fixtures.member(Role.SHOWHOST), Instant.now());
        jdbc.sql("INSERT INTO broadcast_products VALUES (:broadcast, :product, 1)")
                .param("broadcast", scheduled.getId())
                .param("product", product.id())
                .update();

        JsonNode items = items(add(buyer, product, scheduled.getId(), 1));

        assertThat(broadcastOf(items, product).isNull()).isTrue();
    }

    @Test
    @DisplayName("T-370-1 상품마다 파는 기업이 오고, 진행자는 기업과 다른 사람이 진행한 방송에만 온다")
    void sellerAndHost() {
        Product hosted = fixtures.product(90_000, 5);
        Product direct = fixtures.product(39_000, 5);
        Product none = fixtures.product(10_000, 5);
        Broadcast byShowhost = fixtures.liveBroadcast(Instant.now(), hosted);
        Broadcast byCompany = fixtures.liveBroadcast(Instant.now(), direct);
        jdbc.sql("UPDATE broadcasts SET host_id = company_id WHERE id = :id")
                .param("id", byCompany.getId())
                .update();
        add(buyer, hosted, byShowhost.getId(), 1);
        add(buyer, direct, byCompany.getId(), 1);

        JsonNode items = items(add(buyer, none, null, 1));

        for (Product product : List.of(hosted, direct, none)) {
            assertThat(itemOf(items, product).path("companyNickname").asText())
                    .isEqualTo(Fixtures.nicknameOf(product.companyId()));
        }
        JsonNode broadcast = broadcastOf(items, hosted);
        assertThat(broadcast.path("hostNickname").asText())
                .isEqualTo(fixtures.hostNicknameOf(byShowhost));
        assertThat(broadcast.fieldNames())
                .toIterable()
                .containsExactlyInAnyOrder("id", "title", "onAir", "hostNickname");
        assertThat(broadcastOf(items, direct).path("hostNickname").isNull()).isTrue();
        assertThat(broadcastOf(items, none).isNull()).isTrue();
    }

    @Test
    @DisplayName("T-370-2 끝난 지 5분이 지난 방송에서 담은 것은 파는 기업만 온다")
    void sellerStaysAfterBroadcast() {
        Product product = fixtures.product(90_000, 5);
        Broadcast live = fixtures.liveBroadcast(Instant.now(), product);
        add(buyer, product, live.getId(), 1);

        end(live, Duration.ofMinutes(4));
        assertThat(
                        broadcastOf(items(buyer.get("/api/cart")), product)
                                .path("hostNickname")
                                .asText())
                .isEqualTo(fixtures.hostNicknameOf(live));

        end(live, Duration.ofMinutes(6));
        JsonNode item = itemOf(items(buyer.get("/api/cart")), product);
        assertThat(item.path("broadcast").isNull()).isTrue();
        assertThat(item.path("companyNickname").asText())
                .isEqualTo(Fixtures.nicknameOf(product.companyId()));
    }

    @Test
    @DisplayName("T-205-14 20가지까지 담고, 수량은 1부터 99까지다. 없는 상품은 담기지 않는다")
    void limits() {
        Product product = fixtures.product(1_000, 5);
        for (int quantity : new int[] {0, 100}) {
            assertThat(add(buyer, product, null, quantity).errorCode())
                    .isEqualTo("VALIDATION_ERROR");
        }
        assertThat(
                        buyer.post("/api/cart", Map.of("optionId", 999_999_999, "quantity", 1))
                                .errorCode())
                .isEqualTo("NOT_FOUND");
        for (int i = 0; i < 20; i++) {
            assertThat(add(buyer, fixtures.product(1_000, 5), null, 1).status()).isEqualTo(200);
        }

        assertThat(add(buyer, product, null, 1).errorCode()).isEqualTo("CART_FULL");
        assertThat(items(buyer.get("/api/cart"))).hasSize(20);
    }

    @Test
    @DisplayName("T-205-15 고른 것만 주문하고, 산 것만 장바구니에서 빠진다")
    void ordersWhatIChose() {
        long companyId = fixtures.member(Role.COMPANY);
        Product padding = fixtures.product(companyId, 90_000, 5);
        Product knit = fixtures.product(companyId, 39_000, 5);
        Product coat = fixtures.product(companyId, 120_000, 5);
        Broadcast live = fixtures.liveBroadcast(Instant.now(), padding, knit, coat);
        add(buyer, padding, live.getId(), 2);
        add(buyer, knit, live.getId(), 1);
        add(buyer, coat, live.getId(), 1);
        UUID requestId = UUID.randomUUID();
        Map<String, Object> body = order(live.getId(), item(padding, 2), item(knit, 1));

        Answer ordered = buyer.order(requestId, body);

        assertThat(ordered.status()).isEqualTo(201);
        assertThat(ordered.data().path("totalAmount").asInt()).isEqualTo(219_000);
        assertThat(items(buyer.get("/api/cart")).findValuesAsText("optionId"))
                .containsExactly("" + coat.optionId());
        // 답을 못 받아 같은 번호로 다시 보내면, 장바구니에서 빠졌어도 처음의 답이 온다.
        assertThat(buyer.order(requestId, body).body()).isEqualTo(ordered.body());
        assertThat(fixtures.stock(padding)).isEqualTo(3);
    }

    @Test
    @DisplayName("T-205-22 방송 둘과 상품 화면에서 담은 것을 한 번에 주문하고, 상품마다 산 방송이 남는다")
    void fromSeveralBroadcasts() {
        Product padding = fixtures.product(90_000, 5);
        Product knit = fixtures.product(39_000, 5);
        Product coat = fixtures.product(120_000, 5);
        Broadcast one = fixtures.liveBroadcast(Instant.now(), padding);
        Broadcast two = fixtures.liveBroadcast(Instant.now(), knit);
        add(buyer, padding, one.getId(), 1);
        add(buyer, knit, two.getId(), 1);
        add(buyer, coat, null, 1);
        List<Object> items = new ArrayList<>();
        items.addAll((List<?>) order(one.getId(), item(padding, 1)).get("items"));
        items.addAll((List<?>) order(two.getId(), item(knit, 1)).get("items"));
        items.addAll((List<?>) order(null, item(coat, 1)).get("items"));
        Map<String, Object> body = Map.of("fromCart", true, "items", items);

        end(two, Duration.ofMinutes(6));
        assertThat(buyer.order(UUID.randomUUID(), body).errorCode()).isEqualTo("INVALID_STATE");
        assertThat(items(buyer.get("/api/cart"))).hasSize(3);
        assertThat(fixtures.stock(padding)).isEqualTo(5);

        end(two, Duration.ofMinutes(4));
        Answer ordered = buyer.order(UUID.randomUUID(), body);

        assertThat(ordered.data().path("totalAmount").asInt()).isEqualTo(249_000);
        assertThat(items(buyer.get("/api/cart"))).isEmpty();
        JsonNode mine = buyer.get("/api/orders").data().path("orders");
        assertThat(mine).hasSize(1);
        assertThat(mine.at("/0/items/0/broadcast/id").asLong()).isEqualTo(one.getId());
        assertThat(mine.at("/0/items/1/broadcast/id").asLong()).isEqualTo(two.getId());
        assertThat(mine.at("/0/items/2/broadcast").isNull()).isTrue();
    }

    @Test
    @DisplayName("T-205-15 하나라도 품절이면 아무것도 사지지 않고 장바구니도 그대로다")
    void soldOut() {
        Product padding = fixtures.product(90_000, 5);
        Product last = fixtures.product(39_000, 1);
        add(buyer, padding, null, 1);
        add(buyer, last, null, 2);

        Answer refused =
                buyer.order(UUID.randomUUID(), order(null, item(padding, 1), item(last, 2)));

        assertThat(refused.errorCode()).isEqualTo("OUT_OF_STOCK");
        assertThat(items(buyer.get("/api/cart"))).hasSize(2);
        assertThat(fixtures.stock(padding)).isEqualTo(5);
    }

    @Test
    @DisplayName("T-205-16 창 여러 개에서 같은 장바구니를 한꺼번에 주문해도 한 번만 사진다")
    void twoWindows() throws Exception {
        Product padding = fixtures.product(90_000, 50);
        Product knit = fixtures.product(39_000, 50);
        add(buyer, padding, null, 1);
        add(buyer, knit, null, 1);
        List<Callable<Answer>> taps = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            taps.add(() ->
                    buyer.order(UUID.randomUUID(), order(null, item(padding, 1), item(knit, 1))));
        }

        List<Answer> answers = new ArrayList<>();
        try (var threads = Executors.newFixedThreadPool(taps.size())) {
            for (Future<Answer> result : threads.invokeAll(taps)) {
                answers.add(result.get());
            }
        }

        assertThat(answers).filteredOn(answer -> answer.status() == 201).hasSize(1);
        assertThat(answers)
                .filteredOn(answer -> answer.status() != 201)
                .allMatch(answer -> answer.errorCode().equals("CART_CHANGED"));
        assertThat(fixtures.stock(padding)).isEqualTo(49);
        assertThat(fixtures.stock(knit)).isEqualTo(49);
    }

    @Test
    @DisplayName("T-205-16 다른 창에서 수량을 바꿨으면 주문하지 않고, 바꾼 수량이 남는다")
    void quantityChangedElsewhere() {
        Product product = fixtures.product(90_000, 5);
        add(buyer, product, null, 1);
        buyer.put("/api/cart/" + product.optionId(), Map.of("quantity", 3));

        Answer refused = buyer.order(UUID.randomUUID(), order(null, item(product, 1)));

        assertThat(refused.errorCode()).isEqualTo("CART_CHANGED");
        assertThat(fixtures.stock(product)).isEqualTo(5);
        assertThat(items(buyer.get("/api/cart")).get(0).path("quantity").asInt()).isEqualTo(3);
    }

    @Test
    @DisplayName("T-205-17 장바구니는 소비자만 쓰고, 남의 장바구니는 보이지도 바뀌지도 않는다")
    void onlyMine() {
        Product product = fixtures.product(90_000, 5);
        add(buyer, product, null, 2);
        Browser other = Browser.as(port, fixtures.member(Role.BUYER));

        assertThat(items(other.get("/api/cart"))).isEmpty();
        other.delete("/api/cart/" + product.optionId());
        assertThat(other.put("/api/cart/" + product.optionId(), Map.of("quantity", 9)).status())
                .isEqualTo(404);
        assertThat(other.order(UUID.randomUUID(), order(null, item(product, 2))).errorCode())
                .isEqualTo("CART_CHANGED");
        assertThat(items(buyer.get("/api/cart")).get(0).path("quantity").asInt()).isEqualTo(2);

        assertThat(statuses(Browser.visit(port), product)).containsOnly(401);
        for (Role role : List.of(Role.SHOWHOST, Role.COMPANY, Role.ADMIN)) {
            assertThat(statuses(Browser.as(port, fixtures.member(role)), product))
                    .as("%s", role)
                    .containsOnly(403);
        }
    }

    private List<Integer> statuses(Browser browser, Product product) {
        String line = "/api/cart/" + product.optionId();
        return List.of(
                browser.get("/api/cart").status(),
                add(browser, product, null, 1).status(),
                browser.put(line, Map.of("quantity", 1)).status(),
                browser.delete(line).status());
    }

    private void end(Broadcast broadcast, Duration ago) {
        jdbc.sql(
                        """
                        UPDATE broadcasts SET status = 'ENDED', end_reason = 'HOST',
                            started_at = :startedAt, ended_at = :endedAt
                        WHERE id = :id
                        """)
                .param("startedAt", Timestamp.from(Instant.now().minus(ago.plusMinutes(10))))
                .param("endedAt", Timestamp.from(Instant.now().minus(ago)))
                .param("id", broadcast.getId())
                .update();
    }

    private static Answer add(Browser browser, Product product, Long broadcastId, int quantity) {
        Map<String, Object> body = new HashMap<>();
        body.put("optionId", product.optionId());
        body.put("broadcastId", broadcastId);
        body.put("quantity", quantity);
        return browser.post("/api/cart", body);
    }

    private static JsonNode items(Answer cart) {
        assertThat(cart.status()).isEqualTo(200);
        return cart.data().path("items");
    }

    private static JsonNode broadcastOf(JsonNode items, Product product) {
        return itemOf(items, product).path("broadcast");
    }

    private static JsonNode itemOf(JsonNode items, Product product) {
        for (JsonNode item : items) {
            if (item.path("optionId").asLong() == product.optionId()) {
                return item;
            }
        }
        throw new AssertionError("장바구니에 없음: " + product);
    }

    @SafeVarargs
    private static Map<String, Object> order(Long broadcastId, Map<String, Object>... items) {
        for (Map<String, Object> item : items) {
            item.put("broadcastId", broadcastId);
        }
        return Map.of("fromCart", true, "items", List.of(items));
    }

    private static Map<String, Object> item(Product product, int quantity) {
        Map<String, Object> item = new HashMap<>();
        item.put("optionId", product.optionId());
        item.put("quantity", quantity);
        item.put("unitPrice", product.price());
        return item;
    }
}
