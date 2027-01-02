package com.tcomuse.order;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class SellerOrderTest {
    private static final String BASE = "/api/seller/orders";
    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    private Product a;
    private Product b;
    private Browser buyer;
    private Browser seller;
    private long buyerId;

    @BeforeEach
    void setUp() {
        a = fixtures.product(3100, 80);
        b = fixtures.product(7200, 10);
        buyerId = fixtures.member(Role.BUYER);
        buyer = Browser.as(port, buyerId);
        seller = Browser.as(port, a.companyId());
    }

    @Test
    @DisplayName("T-361-1 두 기업이 같은 주문에서 각자 판매한 상품과 금액만 본다")
    void separateCompanies() {
        long id = buy(a, b);
        Browser other = Browser.as(port, b.companyId());
        long item = itemId(id, 0);
        assertThat(cancel(id, UUID.randomUUID(), part(item, 1)).status()).isEqualTo(200);
        var mine = seller.get(BASE + "/" + id).data();
        assertThat(mine).isEqualTo(seller.get(BASE).data().at("/orders/0"));
        assertThat(mine.fieldNames())
                .toIterable()
                .containsExactlyInAnyOrder(
                        "id",
                        "orderedAt",
                        "status",
                        "subtotal",
                        "canceledAmount",
                        "items",
                        "preparedAt",
                        "carrier",
                        "trackingNumber",
                        "shippedAt");
        assertThat(mine.at("/items/0").fieldNames())
                .toIterable()
                .containsExactlyInAnyOrder(
                        "id", "name", "optionName", "quantity", "canceledQuantity", "unitPrice");
        assertThat(mine.path("items").size()).isOne();
        assertThat(mine.path("subtotal").asInt()).isEqualTo(6200);
        assertThat(mine.path("canceledAmount").asInt()).isEqualTo(3100);
        assertThat(mine.at("/items/0/id").asLong()).isEqualTo(item);
        assertThat(seller.put(prepare(id)).status()).isEqualTo(200);
        assertThat(seller.put(ship(id), parcel(item, 1)).status()).isEqualTo(200);

        var theirs = other.get(BASE + "/" + id).data();
        assertThat(theirs.path("items").size()).isOne();
        assertThat(theirs.path("subtotal").asInt()).isEqualTo(14400);
        assertThat(theirs.path("canceledAmount").asInt()).isZero();
        assertThat(theirs.path("trackingNumber").isNull()).isTrue();
        assertThat(theirs.path("status").asText()).isEqualTo("NEW");
        long second = itemId(id, 1);
        assertThat(other.put(prepare(id)).status()).isEqualTo(200);
        assertThat(other.put(ship(id), parcel(item, 1)).status()).isEqualTo(409);
        assertThat(other.put(ship(id), parcel(second, 2, "998877")).status()).isEqualTo(200);
        var items = buyer.get("/api/orders/" + id).data().path("items");
        assertThat(items.at("/0/shipping/trackingNumber").asText()).isEqualTo("0012345678");
        assertThat(items.at("/1/shipping/trackingNumber").asText()).isEqualTo("998877");
    }

    @Test
    @DisplayName("T-361-2 판매하지 않은 기업과 다른 역할, 비로그인은 읽거나 보낼 수 없다")
    void onlyMine() {
        long id = buy(a);
        Browser stranger = Browser.as(port, b.companyId());
        assertThat(stranger.get(BASE).data().path("orders").size()).isZero();
        assertThat(stranger.get(BASE + "/" + id).body())
                .isEqualTo(stranger.get(BASE + "/0").body());
        denied(stranger, id, 404);
        for (Browser visitor :
                List.of(
                        buyer,
                        Browser.as(port, fixtures.member(Role.SHOWHOST)),
                        Browser.as(port, fixtures.member(Role.ADMIN)))) {
            assertThat(visitor.get(BASE).status()).isEqualTo(403);
            denied(visitor, id, 403);
        }
        Browser guest = Browser.visit(port);
        assertThat(guest.get(BASE).status()).isEqualTo(401);
        denied(guest, id, 401);
        assertThat(seller.get(BASE + "/" + id).data().path("status").asText()).isEqualTo("NEW");
    }

    private void denied(Browser visitor, long id, int status) {
        assertThat(visitor.get(BASE + "/" + id).status()).isEqualTo(status);
        assertThat(visitor.put(prepare(id)).status()).isEqualTo(status);
        assertThat(visitor.put(ship(id), parcel(1, 1)).status()).isEqualTo(status);
    }

    @Test
    @DisplayName("T-361-3 결제 대기, 미결제와 결제 기록이 없는 옛 주문은 판매자에게 열리지 않는다")
    void paidOnly() {
        Answer pending = buyer.place(UUID.randomUUID(), Map.of("items", List.of(product(a, 1))));
        long id = pending.data().path("orderId").asLong();
        assertThat(id).isPositive();
        denied(seller, id, 404);
        assertThat(buyer.abandon(pending).status()).isEqualTo(200);
        denied(seller, id, 404);
        long old =
                jdbc.sql(
                                """
                                WITH o AS (
                                    INSERT INTO orders (buyer_id, request_id, total_amount, ordered_at)
                                    VALUES (:buyer, gen_random_uuid(), 3100, now()) RETURNING id
                                )
                                INSERT INTO order_items (order_id, option_id, product_name, unit_price, quantity)
                                SELECT id, :option, '옛 상품', 3100, 1 FROM o RETURNING order_id
                                """)
                        .param("buyer", buyerId)
                        .param("option", a.optionId())
                        .query(Long.class)
                        .single();
        denied(seller, old, 404);
        assertThat(seller.get(BASE).data().path("orders").size()).isZero();
        assertThat(buyer.get("/api/orders/" + old).data().at("/items/0/shipping").isNull())
                .isTrue();
        assertThat(buyer.cancelAll(old).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("T-361-4 준비, 송장 검증과 재시도, 등록한 번호 변경 거절")
    void shipOnce() {
        long id = buy(a);
        long item = itemId(id, 0);
        var body = parcel(item, 2);
        assertThat(buyer.get("/api/orders").data().at("/orders/0/items/0/shipping/status").asText())
                .isEqualTo("PREPARING");
        assertThat(seller.put(ship(id), body).status()).isEqualTo(409);
        var prepared = seller.put(prepare(id)).data();
        assertThat(prepared.path("status").asText()).isEqualTo("PREPARING");
        assertThat(seller.put(prepare(id)).data()).isEqualTo(prepared);
        assertThat(seller.get(BASE + "?status=PREPARING").data().at("/orders/0"))
                .isEqualTo(prepared);
        for (String bad : List.of("", "123", "12 3456", "999--999", "ABCDEF", "0".repeat(41))) {
            assertThat(seller.put(ship(id), parcel(item, 2, bad)).status()).isEqualTo(400);
        }
        assertThat(
                        seller.put(
                                        ship(id),
                                        Map.of(
                                                "carrier",
                                                " ",
                                                "trackingNumber",
                                                "123456",
                                                "items",
                                                List.of(part(item, 2))))
                                .status())
                .isEqualTo(400);
        JsonNode sent = seller.put(ship(id), body).data();
        assertThat(sent.path("status").asText()).isEqualTo("SHIPPED");
        assertThat(sent.path("shippedAt").isTextual()).isTrue();
        assertThat(seller.put(ship(id), body).data()).isEqualTo(sent);
        assertThat(seller.put(prepare(id)).data()).isEqualTo(sent);
        assertThat(seller.put(ship(id), parcel(item, 2, "123456")).status()).isEqualTo(409);
        assertThat(seller.get(BASE + "?status=SHIPPED").data().at("/orders/0")).isEqualTo(sent);
        var shipping = buyer.get("/api/orders").data().at("/orders/0/items/0/shipping");
        assertThat(shipping.path("status").asText()).isEqualTo("SHIPPED");
        assertThat(shipping.path("carrier").asText()).isEqualTo("살구택배");
        assertThat(shipping.path("trackingNumber").asText()).isEqualTo("0012345678");
    }

    @Test
    @DisplayName("T-361-5 같은 기업의 상품을 나눠 보낼 수 없고 취소 뒤에는 남은 수량을 다시 확인한다")
    void recheckQuantity() {
        Product second = fixtures.product(a.companyId(), 1300, 5);
        long id = buy(a, second);
        long item = itemId(id, 0);
        long next = itemId(id, 1);
        seller.put(prepare(id));
        assertThat(seller.put(ship(id), parcel(item, 2)).status()).isEqualTo(409);
        assertThat(cancel(id, UUID.randomUUID(), part(item, 1), part(next, 2)).status())
                .isEqualTo(200);
        assertThat(seller.put(ship(id), parcel(item, 2)).status()).isEqualTo(409);
        assertThat(seller.put(ship(id), parcel(item, 1)).status()).isEqualTo(200);
        assertThat(buyer.get("/api/orders/" + id).data().at("/items/1/shipping").isNull()).isTrue();

        long canceled = buy(a);
        long last = itemId(canceled, 0);
        seller.put(prepare(canceled));
        buyer.cancelAll(canceled);
        assertThat(seller.put(prepare(canceled)).status()).isEqualTo(409);
        assertThat(seller.put(ship(canceled), parcel(last, 2)).status()).isEqualTo(409);
        assertThat(seller.get(BASE + "?status=CANCELED").data().at("/orders/0/id").asLong())
                .isEqualTo(canceled);
        assertThat(seller.get(BASE + "?status=PREPARING").data().path("orders").size()).isZero();
    }

    @Test
    @DisplayName("T-361-6 발송한 상품이 섞인 취소는 모두 거절하고 성공한 취소 재요청과 타사 상품 취소는 허용한다")
    void mixedCancellation() {
        long id = buy(a, b);
        var one = part(itemId(id, 0), 1);
        var other = part(itemId(id, 1), 1);
        UUID retry = UUID.randomUUID();
        assertThat(cancel(id, retry, one).status()).isEqualTo(200);
        seller.put(prepare(id));
        assertThat(seller.put(ship(id), parcel(itemId(id, 0), 1)).status()).isEqualTo(200);
        assertThat(cancel(id, retry, one).status()).isEqualTo(200);
        assertThat(cancel(id, UUID.randomUUID(), other, one).status()).isEqualTo(409);
        assertThat(fixtures.stock(a)).isEqualTo(79);
        assertThat(fixtures.stock(b)).isEqualTo(8);
        assertThat(refunds(id)).isEqualTo(3100);
        assertThat(cancel(id, UUID.randomUUID(), other).status()).isEqualTo(200);
        assertThat(refunds(id)).isEqualTo(10300);
    }

    @Test
    @DisplayName("T-361-6 같은 수량을 동시에 발송하고 취소해도 하나만 반영된다")
    void race() throws Exception {
        long id = buy(a);
        long item = itemId(id, 0);
        seller.put(prepare(id));
        var start = new CyclicBarrier(2);
        try (var threads = Executors.newFixedThreadPool(2)) {
            var sending =
                    threads.submit(() -> {
                        start.await(5, TimeUnit.SECONDS);
                        return seller.put(ship(id), parcel(item, 2));
                    });
            var canceling =
                    threads.submit(() -> {
                        start.await(5, TimeUnit.SECONDS);
                        return cancel(id, UUID.randomUUID(), part(item, 1));
                    });
            Answer sent = sending.get(15, TimeUnit.SECONDS);
            Answer canceled = canceling.get(15, TimeUnit.SECONDS);
            assertThat(List.of(sent.status(), canceled.status()))
                    .containsExactlyInAnyOrder(200, 409);
            boolean shipped = sent.status() == 200;
            assertThat(fixtures.stock(a)).isEqualTo(shipped ? 78 : 79);
            assertThat(refunds(id)).isEqualTo(shipped ? 0 : 3100);
            assertThat(
                            buyer.get("/api/orders/" + id)
                                    .data()
                                    .at("/items/0/shipping/status")
                                    .asText())
                    .isEqualTo(shipped ? "SHIPPED" : "PREPARING");
        }
    }

    private int refunds(long id) {
        return jdbc.sql("SELECT coalesce(sum(amount),0) FROM refunds WHERE order_id = :id")
                .param("id", id)
                .query(Integer.class)
                .single();
    }

    @Test
    @DisplayName("T-361-7 빈 목록과 30건씩 이어 읽기")
    void pages() {
        assertThat(seller.get(BASE).data().path("orders").size()).isZero();
        long oldest = buy(a);
        for (int i = 0; i < 30; i++) {
            buy(a);
        }
        buy(b);
        long preparing = buy(a);
        assertThat(seller.put(prepare(preparing)).status()).isEqualTo(200);
        long canceled = buy(a);
        assertThat(buyer.cancelAll(canceled).status()).isEqualTo(200);
        JsonNode page = seller.get(BASE).data();
        assertThat(page.path("orders").size()).isEqualTo(30);
        long cursor = page.path("nextBefore").asLong();
        assertThat(cursor).isEqualTo(page.at("/orders/29/id").asLong());
        JsonNode rest = seller.get(BASE + "?before=" + cursor).data();
        assertThat(rest.path("orders").size()).isOne();
        assertThat(rest.at("/orders/0/id").asLong()).isEqualTo(oldest);
        assertThat(rest.path("nextBefore").isNull()).isTrue();
    }

    @Test
    @DisplayName("T-361-7 자사 상품이 모두 취소된 주문만 준비 여부와 관계없이 취소 탭에 나온다")
    void tabsByCompany() {
        Product second = fixtures.product(a.companyId(), 1300, 5);
        long before = buy(a);
        assertThat(buyer.cancelAll(before).status()).isEqualTo(200);
        long mixed = buy(a, second, b);
        var mine = seller.put(prepare(mixed)).data().path("items");
        assertThat(mine.size()).isEqualTo(2);
        long firstItem = mine.at("/0/id").asLong();
        long secondItem = mine.at("/1/id").asLong();
        assertThat(cancel(mixed, UUID.randomUUID(), part(firstItem, 2)).status()).isEqualTo(200);
        assertThat(seller.get(BASE + "?status=PREPARING").data().at("/orders/0"))
                .isEqualTo(seller.get(BASE + "/" + mixed).data());
        assertThat(seller.get(BASE + "?status=CANCELED").data().at("/orders/0/id").asLong())
                .isEqualTo(before);

        assertThat(cancel(mixed, UUID.randomUUID(), part(secondItem, 2)).status()).isEqualTo(200);
        assertThat(seller.get(BASE + "?status=PREPARING").data().path("orders").size()).isZero();
        var canceled = seller.get(BASE + "?status=CANCELED").data().path("orders");
        assertThat(canceled.size()).isEqualTo(2);
        assertThat(canceled.get(0)).isEqualTo(seller.get(BASE + "/" + mixed).data());
        assertThat(canceled.at("/1/id").asLong()).isEqualTo(before);

        Browser other = Browser.as(port, b.companyId());
        assertThat(other.get(BASE).data().at("/orders/0/id").asLong()).isEqualTo(mixed);
        assertThat(other.get(BASE + "?status=CANCELED").data().path("orders").size()).isZero();
    }

    private long buy(Product... products) {
        var items = java.util.Arrays.stream(products).map(p -> product(p, 2)).toList();
        Answer bought = buyer.order(UUID.randomUUID(), Map.of("items", items));
        assertThat(bought.status()).isEqualTo(201);
        return bought.data().path("orderId").asLong();
    }

    private Map<String, Object> product(Product product, int quantity) {
        return Map.of(
                "optionId", product.optionId(), "quantity", quantity, "unitPrice", product.price());
    }

    private long itemId(long id, int index) {
        return buyer.get("/api/orders/" + id).data().at("/items/" + index + "/id").asLong();
    }

    private static String prepare(long id) {
        return BASE + "/" + id + "/prepare";
    }

    private static String ship(long id) {
        return BASE + "/" + id + "/shipment";
    }

    private static Map<String, Object> parcel(long item, int quantity) {
        return parcel(item, quantity, "0012345678");
    }

    private static Map<String, Object> parcel(long item, int quantity, String tracking) {
        return Map.of(
                "carrier",
                "살구택배",
                "trackingNumber",
                tracking,
                "items",
                List.of(part(item, quantity)));
    }

    private static Map<String, Object> part(long item, int quantity) {
        return Map.of("orderItemId", item, "quantity", quantity);
    }

    @SafeVarargs
    private final Answer cancel(long id, UUID key, Map<String, Object>... items) {
        return buyer.post(key, "/api/orders/" + id + "/cancel", Map.of("items", List.of(items)));
    }
}
