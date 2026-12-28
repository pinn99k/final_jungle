package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class BroadcastComparisonTest {
    private static final String PATH = "/api/broadcasts/comparison";

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private BroadcastRepository broadcasts;
    @Autowired private BroadcastEventStore events;
    @Autowired private JdbcClient jdbc;

    @Test
    @DisplayName("T-285-1 상품별 주문은 옵션을 합치고 시청자 평균만 입장 기록이 있는 방송으로 나눈다")
    void perBroadcastAverages() {
        long company = fixtures.member(Role.COMPANY);
        long host = fixtures.member(Role.SHOWHOST);
        Product knit = fixtures.product(company, 1001, 10);
        Product other = fixtures.product(company, 2500, 10);
        long extra =
                jdbc.sql(
                                "INSERT INTO product_options(product_id, size, stock) VALUES (:id, 'L', 5) RETURNING id")
                        .param("id", knit.id())
                        .query(Long.class)
                        .single();
        Broadcast first = live(company, host, knit, other);
        events.entered(first, UUID.randomUUID(), null, first.getStartedAt());
        Browser buyer = Browser.as(port, fixtures.member(Role.BUYER));
        var items =
                List.of(
                        item(knit.optionId(), 1, 1001),
                        item(extra, 2, 1001),
                        item(other.optionId(), 1, 2500));
        assertThat(
                        buyer.order(
                                        UUID.randomUUID(),
                                        Map.of("broadcastId", first.getId(), "items", items))
                                .status())
                .isEqualTo(201);
        end(first);

        Broadcast second = live(company, host, knit);
        UUID visitor = UUID.randomUUID();
        events.entered(second, visitor, null, second.getStartedAt());
        events.entered(second, visitor, null, second.getStartedAt().plusSeconds(1));
        events.entered(second, UUID.randomUUID(), null, second.getStartedAt().plusSeconds(2));
        end(second);
        end(live(company, host, knit));
        var late =
                Map.of(
                        "broadcastId",
                        second.getId(),
                        "items",
                        List.of(item(knit.optionId(), 1, 1001)));
        assertThat(buyer.order(UUID.randomUUID(), late).status()).isEqualTo(201);
        fixtures.changePrice(knit, 5000);

        JsonNode data = compare(company);
        assertThat(data.path("hosts")).hasSize(1);
        JsonNode row = data.at("/hosts/0");
        assertThat(row.path("broadcastCount").asInt()).isEqualTo(3);
        assertThat(row.path("recordedCount").asInt()).isEqualTo(2);
        assertThat(row.path("averageVisitors").asDouble()).isEqualTo(1.5);
        assertThat(row.path("averageOrders").asDouble()).isEqualTo(0.7);
        assertThat(row.path("averageSales").asLong()).isEqualTo(2168);
        assertThat(data.path("products")).hasSize(2);
        JsonNode product = data.at("/products/0");
        assertThat(product.path("productId").asLong()).isEqualTo(knit.id());
        assertThat(product.path("broadcastCount").asInt()).isEqualTo(3);
        assertThat(product.path("averageQuantity").asDouble()).isEqualTo(1.3);
        assertThat(product.path("averageOrders").asDouble()).isEqualTo(0.7);
        assertThat(product.path("averageSales").asLong()).isEqualTo(1335);
        assertThat(data.at("/products/1/productId").asLong()).isEqualTo(other.id());
        assertThat(data.at("/products/1/averageSales").asLong()).isEqualTo(2500);
        assertThat(data.toString())
                .doesNotContain(visitor.toString(), "buyerId", "hostId", "timeline");
    }

    @Test
    @DisplayName("T-285-2 기업은 직접 진행하거나 맡긴 종료 방송만, 쇼호스트는 맡아 소개한 상품만 본다")
    void scopesBothTables() {
        long company = fixtures.member(Role.COMPANY);
        long other = fixtures.member(Role.COMPANY);
        long host = fixtures.member(Role.SHOWHOST);
        Product a = fixtures.product(company, 1000, 1);
        Product b = fixtures.product(other, 1000, 1);
        end(introduce(company, host, a));
        end(introduce(company, company, a));
        end(introduce(other, host, b));
        introduce(company, host, a);
        fixtures.scheduledBroadcast(company, host, Instant.now());

        JsonNode mine = compare(company);
        assertThat(mine.path("hosts"))
                .hasSize(2)
                .allMatch(h -> h.path("broadcastCount").asInt() == 1);
        assertThat(mine.path("hosts")).anyMatch(h -> h.path("selfHosted").asBoolean());
        assertThat(mine.path("hosts"))
                .anyMatch(h -> h.path("name").asText().equals(Fixtures.nicknameOf(host)));
        assertThat(mine.path("hosts"))
                .allMatch(h ->
                        h.path("averageVisitors").isNull()
                                && h.path("recordedCount").asInt(-1) == 0);
        assertThat(mine.path("products")).hasSize(1);
        assertThat(mine.at("/products/0/productId").asLong()).isEqualTo(a.id());
        assertThat(mine.at("/products/0/broadcastCount").asInt()).isEqualTo(2);
        assertThat(mine.at("/products/0/averageOrders").asDouble(-1)).isZero();

        JsonNode assigned = compare(host);
        assertThat(assigned.path("hosts").isArray()).isTrue();
        assertThat(assigned.path("hosts")).isEmpty();
        assertThat(assigned.path("products"))
                .hasSize(2)
                .allMatch(p -> p.path("broadcastCount").asInt() == 1)
                .extracting(p -> p.path("productId").asLong())
                .containsExactlyInAnyOrder(a.id(), b.id());
    }

    @Test
    @DisplayName("T-293-1 운영자는 같은 방송의 개별 리포트만 열고 성과 비교는 열 수 없다")
    void adminCanOnlyReadIndividualReports() {
        long company = fixtures.member(Role.COMPANY);
        Broadcast broadcast = introduce(company, company, fixtures.product(company, 1000, 1));
        end(broadcast);
        Browser admin = Browser.as(port, fixtures.member(Role.ADMIN));
        assertThat(admin.get("/api/broadcasts/" + broadcast.getId() + "/report").status())
                .isEqualTo(200);
        assertThat(admin.get(PATH).status()).isEqualTo(403);
    }

    @Test
    @DisplayName("T-293-2 쇼호스트는 소개한 방송만 한 번씩 세고 설명이 끝난 뒤의 주문도 합친다")
    void showhostAveragesOnlyIntroducedProducts() {
        long company = fixtures.member(Role.COMPANY);
        long host = fixtures.member(Role.SHOWHOST);
        Product knit = fixtures.product(company, 1000, 10);
        Product coat = fixtures.product(company, 2500, 10);
        Browser buyer = Browser.as(port, fixtures.member(Role.BUYER));
        Broadcast first = live(company, host, knit, coat);
        Instant start = first.getStartedAt();
        events.productChanged(first, knit.id(), start);
        events.productCleared(first, start.plusSeconds(5));
        events.productChanged(first, knit.id(), start.plusSeconds(10));
        events.productCleared(first, start.plusSeconds(15));
        var items = List.of(item(knit.optionId(), 3, 1000), item(coat.optionId(), 1, 2500));
        assertThat(
                        buyer.order(
                                        UUID.randomUUID(),
                                        Map.of("broadcastId", first.getId(), "items", items))
                                .status())
                .isEqualTo(201);
        end(first);
        end(introduce(company, host, knit));

        Broadcast registered = live(company, host, knit);
        var order =
                Map.of(
                        "broadcastId",
                        registered.getId(),
                        "items",
                        List.of(item(knit.optionId(), 3, 1000)));
        assertThat(buyer.order(UUID.randomUUID(), order).status()).isEqualTo(201);
        end(registered);

        JsonNode products = compare(host).path("products");
        assertThat(products).hasSize(1);
        JsonNode row = products.get(0);
        assertThat(row.path("productId").asLong()).isEqualTo(knit.id());
        assertThat(row.path("broadcastCount").asInt()).isEqualTo(2);
        assertThat(row.path("averageQuantity").asDouble()).isEqualTo(1.5);
        assertThat(row.path("averageOrders").asDouble()).isEqualTo(0.5);
        assertThat(row.path("averageSales").asLong()).isEqualTo(1500);

        JsonNode all = compare(company).path("products");
        assertThat(all).hasSize(2);
        assertThat(all.at("/0/broadcastCount").asInt()).isEqualTo(3);
        assertThat(all.at("/0/averageSales").asLong()).isEqualTo(2000);
        assertThat(all.at("/1/averageSales").asLong()).isEqualTo(2500);
    }

    @Test
    @DisplayName("T-293-2 등록만 한 상품을 다른 사람이 소개해도 본인에게는 빈 목록이다")
    void noIntroductionsByThisHost() {
        long company = fixtures.member(Role.COMPANY);
        long host = fixtures.member(Role.SHOWHOST);
        Product knit = fixtures.product(company, 1000, 1);
        end(live(company, host, knit));
        end(introduce(company, fixtures.member(Role.SHOWHOST), knit));

        JsonNode data = compare(host);
        assertThat(data.path("hosts")).isEmpty();
        assertThat(data.path("products")).isEmpty();
    }

    @Test
    @DisplayName("T-285-2 비교할 방송이 없으면 빈 목록이고 비로그인과 소비자는 거절한다")
    void emptyAndForbidden() {
        JsonNode empty = compare(fixtures.member(Role.COMPANY));
        assertThat(empty.path("hosts").isArray()).isTrue();
        assertThat(empty.path("products").isArray()).isTrue();
        assertThat(empty.path("hosts")).isEmpty();
        assertThat(empty.path("products")).isEmpty();
        assertThat(Browser.visit(port).get(PATH).status()).isEqualTo(401);
        assertThat(Browser.as(port, fixtures.member(Role.BUYER)).get(PATH).status()).isEqualTo(403);
    }

    private Broadcast introduce(long company, long host, Product product) {
        Broadcast broadcast = live(company, host, product);
        events.productChanged(broadcast, product.id(), broadcast.getStartedAt());
        return broadcast;
    }

    private Broadcast live(long company, long host, Product... products) {
        Instant start = Instant.now().minusSeconds(30);
        Broadcast broadcast = fixtures.scheduledBroadcast(company, host, start);
        broadcast.start(start);
        for (int i = 0; i < products.length; i++) {
            jdbc.sql("INSERT INTO broadcast_products VALUES (:broadcast, :product, :position)")
                    .param("broadcast", broadcast.getId())
                    .param("product", products[i].id())
                    .param("position", i + 1)
                    .update();
        }
        return broadcasts.save(broadcast);
    }

    private void end(Broadcast broadcast) {
        broadcast.end(EndReason.HOST, Instant.now());
        broadcasts.save(broadcast);
    }

    private Map<String, Object> item(long optionId, int quantity, int price) {
        return Map.of("optionId", optionId, "quantity", quantity, "unitPrice", price);
    }

    private JsonNode compare(long member) {
        var response = Browser.as(port, member).get(PATH);
        assertThat(response.status()).isEqualTo(200);
        return response.data();
    }
}
