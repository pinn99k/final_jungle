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
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class MyOrdersTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;

    private Browser buyer;

    @BeforeEach
    void setUp() {
        buyer = Browser.as(port, fixtures.member(Role.BUYER));
    }

    @Test
    @DisplayName("T-130 내 주문이 최근 것부터 살 때의 이름과 가격, 산 방송과 함께 나온다")
    void mine() {
        Product padding = fixtures.product(90_000, 5);
        Product knit = fixtures.product(padding.companyId(), 39_000, 5);
        Broadcast broadcast = fixtures.liveBroadcast(Instant.now(), padding, knit);
        long inBroadcast = order(buyer, broadcast.getId(), padding, knit);
        long outside = order(buyer, null, knit);
        order(Browser.as(port, fixtures.member(Role.BUYER)), null, knit);
        fixtures.changePrice(padding, 95_000);

        JsonNode page = buyer.get("/api/orders").data();

        assertThat(ids(page)).containsExactly(outside, inBroadcast);
        assertThat(page.path("nextBefore").isNull()).isTrue();
        assertThat(page.at("/orders/0/items/0/broadcast").isNull()).isTrue();
        JsonNode bought = page.at("/orders/1");
        assertThat(bought.path("totalAmount").asInt()).isEqualTo(129_000);
        assertThat(Instant.parse(bought.path("orderedAt").asText()))
                .isBetween(Instant.now().minusSeconds(60), Instant.now());
        assertThat(bought.at("/items/0/broadcast/id").asLong()).isEqualTo(broadcast.getId());
        assertThat(bought.at("/items/0/broadcast/title").asText()).isEqualTo("시험 방송");
        assertThat(bought.at("/items/0/broadcast/hostNickname").asText())
                .isEqualTo(fixtures.hostNicknameOf(broadcast));
        assertThat(bought.path("items")).hasSize(2);
        JsonNode item = bought.at("/items/0");
        assertThat(item.path("productId").asLong()).isEqualTo(padding.id());
        assertThat(item.path("name").asText()).isEqualTo("시험 상품");
        assertThat(item.path("optionName").isNull()).as("나누지 않고 파는 상품").isTrue();
        assertThat(item.path("imageUrl").asText()).isEqualTo("/x.svg");
        assertThat(item.path("unitPrice").asInt()).isEqualTo(90_000);
        assertThat(item.path("quantity").asInt()).isEqualTo(1);

        assertThat(buyer.get("/api/orders/" + inBroadcast).data()).isEqualTo(bought);
    }

    @ParameterizedTest(name = "{0} {1}: {2}")
    @DisplayName("T-281-5 산 색과 크기가 살 때의 말로 남고, 기업이 이름을 고쳐도 그대로다")
    @CsvSource({"아이보리, M, 아이보리 / M", "차콜, , 차콜", ", 270, 270"})
    void remembersOption(String color, String size, String name) {
        Product padding = fixtures.product(90_000, 5);
        writeOption(padding, color, size);
        long order = order(buyer, null, padding);
        writeOption(padding, "다른 색", "다른 크기");

        assertThat(buyer.get("/api/orders/" + order).data().at("/items/0/optionName").asText())
                .isEqualTo(name);
    }

    private void writeOption(Product product, String color, String size) {
        jdbc.sql("UPDATE product_options SET color = :color, size = :size WHERE id = :id")
                .param("color", color, Types.VARCHAR)
                .param("size", size, Types.VARCHAR)
                .param("id", product.optionId())
                .update();
    }

    @Test
    @DisplayName("T-130 주문이 많으면 나눠 오고, 읽는 사이에 새로 사도 겹치거나 빠지지 않는다")
    void manyOrders() {
        Product product = fixtures.product(1_000, 100);
        List<Long> newestFirst = new ArrayList<>();
        for (int i = 0; i < 31; i++) {
            newestFirst.addFirst(order(buyer, null, product));
        }

        JsonNode first = buyer.get("/api/orders").data();
        order(buyer, null, product);
        JsonNode rest = buyer.get("/api/orders?before=" + first.path("nextBefore").asLong()).data();

        assertThat(ids(first)).hasSize(30);
        assertThat(rest.path("nextBefore").isNull()).isTrue();
        List<Long> all = new ArrayList<>(ids(first));
        all.addAll(ids(rest));
        assertThat(all).isEqualTo(newestFirst);
    }

    @Test
    @DisplayName("T-130 산 것이 없으면 빈 목록이다")
    void nothingYet() {
        Answer answer = buyer.get("/api/orders");

        assertThat(answer.status()).isEqualTo(200);
        assertThat(answer.data().path("orders").isArray()).isTrue();
        assertThat(answer.data().path("orders")).isEmpty();
    }

    @Test
    @DisplayName("T-205-1 내 주문을 이어서 여러 번 열어도 서버가 계속 답한다")
    void keepsAnswering() {
        long orderId = order(buyer, null, fixtures.product(90_000, 5));

        // DB 연결은 모두 10개다. 읽을 때마다 하나씩 돌려주지 않으면 열한 번째부터 막힌다.
        for (int i = 0; i < 15; i++) {
            assertThat(buyer.get("/api/orders").status()).as("%d번째", i + 1).isEqualTo(200);
            assertThat(buyer.get("/api/orders/" + orderId).status()).isEqualTo(200);
        }
    }

    @Test
    @DisplayName("T-131 남의 주문 번호는 없는 번호와 똑같이 답하고, 숫자가 아니면 400이다")
    void othersOrder() {
        long orderId = order(buyer, null, fixtures.product(90_000, 5));
        Browser other = Browser.as(port, fixtures.member(Role.BUYER));

        Answer others = other.get("/api/orders/" + orderId);

        assertThat(others.status()).isEqualTo(404);
        assertThat(others.body()).isEqualTo(other.get("/api/orders/999999999").body());
        assertThat(buyer.get("/api/orders/" + orderId).status()).isEqualTo(200);
        assertThat(buyer.get("/api/orders/abc").status()).isEqualTo(400);
        assertThat(buyer.get("/api/orders?before=abc").status()).isEqualTo(400);
    }

    @Test
    @DisplayName("T-131 로그인한 소비자만 본다")
    void onlyBuyers() {
        long orderId = order(buyer, null, fixtures.product(90_000, 5));

        for (String path : List.of("/api/orders", "/api/orders/" + orderId)) {
            assertThat(Browser.visit(port).get(path).status()).as(path).isEqualTo(401);
            for (Role role : List.of(Role.SHOWHOST, Role.COMPANY, Role.ADMIN)) {
                assertThat(Browser.as(port, fixtures.member(role)).get(path).status())
                        .as("%s %s", role, path)
                        .isEqualTo(403);
            }
        }
    }

    private static long order(Browser browser, Long broadcastId, Product... products) {
        Map<String, Object> body =
                Map.of(
                        "items",
                        Arrays.stream(products)
                                .map(product -> {
                                    Map<String, Object> item = new HashMap<>();
                                    item.put("optionId", product.optionId());
                                    item.put("broadcastId", broadcastId);
                                    item.put("quantity", 1);
                                    item.put("unitPrice", product.price());
                                    return item;
                                })
                                .toList());
        Answer answer = browser.order(UUID.randomUUID(), body);
        assertThat(answer.status()).isEqualTo(201);
        return answer.data().path("orderId").asLong();
    }

    private static List<Long> ids(JsonNode page) {
        List<Long> ids = new ArrayList<>();
        page.path("orders").forEach(order -> ids.add(order.path("id").asLong()));
        return ids;
    }
}
