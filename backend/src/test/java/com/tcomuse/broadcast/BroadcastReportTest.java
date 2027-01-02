package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.io.ByteArrayInputStream;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class BroadcastReportTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private BroadcastEventStore events;
    @Autowired private BroadcastClickBuffer clicks;
    @Autowired private BroadcastRepository broadcasts;
    @Autowired private JdbcClient jdbc;

    private long companyId;
    private long hostId;
    private long id;
    private Browser host;
    private String report;

    @BeforeEach
    void schedule() {
        companyId = fixtures.member(Role.COMPANY);
        hostId = fixtures.member(Role.SHOWHOST);
        host = Browser.as(port, hostId);
        id = fixtures.scheduledBroadcast(companyId, hostId, Instant.now()).getId();
        report = "/api/broadcasts/" + id + "/report";
    }

    @Test
    @DisplayName("T-60 입장과 주문을 따로 세고 다른 방송의 주문은 뺀다")
    void countsOnlyThisBroadcast() {
        long buyer = fixtures.member(Role.BUYER);
        long otherId = fixtures.scheduledBroadcast(companyId, hostId, Instant.now()).getId();
        assertThat(host.post("/api/broadcasts/" + id + "/start").status()).isEqualTo(200);
        Broadcast broadcast = broadcasts.findById(id).orElseThrow();
        UUID visitor = UUID.randomUUID();
        events.entered(broadcast, visitor, buyer, Instant.now());
        events.entered(broadcast, visitor, buyer, Instant.now());
        events.entered(broadcast, UUID.randomUUID(), null, Instant.now());

        UUID request = UUID.randomUUID();
        order(buyer, id, request, 90_000);
        order(buyer, id, request, 90_000);
        order(buyer, id, UUID.randomUUID(), 39_000);
        order(buyer, otherId, UUID.randomUUID(), 15_000);
        order(buyer, null, UUID.randomUUID(), 10_000);
        assertThat(host.post("/api/broadcasts/" + id + "/end").status()).isEqualTo(200);

        Answer answer = Browser.as(port, companyId).get(report);
        assertThat(answer.status()).isEqualTo(200);
        JsonNode data = answer.data();
        assertThat(data.properties())
                .extracting(java.util.Map.Entry::getKey)
                .containsExactlyInAnyOrder(
                        "visitorCount",
                        "peak",
                        "trend",
                        "averageWatchMs",
                        "durationMs",
                        "chatCount",
                        "productClicks",
                        "sceneViews",
                        "products",
                        "orderCount",
                        "salesAmount",
                        "endReason",
                        "timeline");
        assertThat(data.path("peak").isNull()).isTrue();
        assertThat(data.path("trend")).isEmpty();
        assertThat(data.path("averageWatchMs").isNull()).isTrue();
        assertThat(data.path("timeline")).hasSize(6);
        assertThat(data.path("visitorCount").asLong()).isEqualTo(2);
        assertThat(data.path("orderCount").asLong()).isEqualTo(2);
        assertThat(data.path("salesAmount").asLong()).isEqualTo(129_000);
        assertThat(data.path("endReason").asText()).isEqualTo("HOST");
    }

    @Test
    @DisplayName("T-60 입장 기록이 없으면 인원은 비워 두고 주문이 없으면 0으로 센다")
    void distinguishesMissingRecordsFromZeroOrders() {
        host.post("/api/broadcasts/" + id + "/start");
        host.post("/api/broadcasts/" + id + "/end");

        JsonNode data = host.get(report).data();
        assertThat(data.path("visitorCount").isNull()).isTrue();
        assertThat(data.path("orderCount").asLong(-1)).isZero();
        assertThat(data.path("salesAmount").asLong(-1)).isZero();
    }

    @Test
    @DisplayName("T-61 담당 기업과 쇼호스트, 운영자는 방송이 끝난 뒤에만 읽는다")
    void onlyAfterEnd() {
        Browser company = Browser.as(port, companyId);
        Browser admin = Browser.as(port, fixtures.member(Role.ADMIN));
        for (Browser viewer : new Browser[] {company, host, admin}) {
            assertThat(viewer.get(report).status()).isEqualTo(409);
        }
        host.post("/api/broadcasts/" + id + "/start");
        for (Browser viewer : new Browser[] {company, host, admin}) {
            assertThat(viewer.get(report).errorCode()).isEqualTo("INVALID_STATE");
        }
        host.post("/api/broadcasts/" + id + "/end");
        for (Browser viewer : new Browser[] {company, host, admin}) {
            assertThat(viewer.get(report).status()).isEqualTo(200);
        }
    }

    @Test
    @DisplayName("T-61 남의 방송은 없는 방송과 같고 소비자와 비로그인은 열 수 없다")
    void deniesOtherViewers() {
        Browser otherCompany = Browser.as(port, fixtures.member(Role.COMPANY));
        Browser otherHost = Browser.as(port, fixtures.member(Role.SHOWHOST));
        assertThat(otherCompany.get(report).status()).isEqualTo(404);
        assertThat(otherHost.get(report).status()).isEqualTo(404);
        host.post("/api/broadcasts/" + id + "/start");
        host.post("/api/broadcasts/" + id + "/end");

        assertThat(Browser.visit(port).get(report).status()).isEqualTo(401);
        assertThat(Browser.as(port, fixtures.member(Role.BUYER)).get(report).status())
                .isEqualTo(403);
        Answer missing = host.get("/api/broadcasts/0/report");
        assertThat(missing.status()).isEqualTo(404);
        assertThat(otherCompany.get(report)).isEqualTo(missing);
        assertThat(otherHost.get(report)).isEqualTo(missing);
    }

    @Test
    @DisplayName("T-94 T-280 상품과 입장, 욕설 채팅 차단, 구매, 종료를 방송 시각 순으로 합친다")
    void mergesRecordsInBroadcastTime() throws Exception {
        var first = fixtures.product(companyId, 1000, 1);
        var second = fixtures.product(companyId, 2000, 1);
        // DB는 마이크로초로 반올림한다. 나노초가 남으면 시작이 늦어져 1000이 999가 된다.
        Instant start = Instant.ofEpochMilli(System.currentTimeMillis() - 60_000);
        Broadcast live = fixtures.liveBroadcast(start, first, second);
        long buyer = fixtures.member(Role.BUYER);
        events.started(live, start);
        events.chatBlocked(live, buyer, start.plusSeconds(20));
        events.entered(live, UUID.randomUUID(), buyer, start.plusMillis(1500));
        events.productChanged(live, first.id(), start.plusMillis(1000));
        events.productCleared(live, start.plusSeconds(20));
        events.started(fixtures.liveBroadcast(start), start);
        jdbc.sql(
                        """
                        WITH sale AS (
                            INSERT INTO orders (buyer_id, request_id, total_amount, ordered_at)
                            VALUES (:buyer, :request, 3000, now()) RETURNING id
                        )
                        INSERT INTO order_items (order_id, option_id, product_name, unit_price, quantity, broadcast_id, offset_ms)
                        SELECT id, :first, 'A', 1000, 1, :id, 20000 FROM sale
                        UNION ALL SELECT id, :second, 'B', 2000, 1, :id, 20000 FROM sale
                        """)
                .param("buyer", buyer)
                .param("id", live.getId())
                .param("request", UUID.randomUUID())
                .param("first", first.optionId())
                .param("second", second.optionId())
                .update();
        Instant end = start.plusSeconds(20);
        live.end(EndReason.OPERATOR, end);
        broadcasts.save(live);
        events.ended(live, end);

        String path = "/api/broadcasts/" + live.getId() + "/report";
        Browser company = Browser.as(port, companyId);
        JsonNode data = company.get(path).data();
        assertThat(data.path("orderCount").asLong()).isOne();
        assertThat(data.path("salesAmount").asLong()).isEqualTo(3000);
        assertThat(data.path("endReason").asText()).isEqualTo("OPERATOR");
        assertThat(data.path("products")).hasSize(2);
        assertThat(data.at("/products/0/introducedMs").asLong()).isEqualTo(19000);
        assertThat(data.at("/products/1/introducedMs").isNull()).isTrue();
        assertThat(data.at("/products/0/newVisitorCount").asInt()).isOne();
        assertThat(data.at("/products/1/newVisitorCount").isNull()).isTrue();
        assertThat(data.at("/products/0/buyerCount").asInt()).isOne();
        assertThat(data.at("/products/1/buyerCount").asInt()).isOne();
        assertThat(data.at("/products/0/orderCount").asInt()).isOne();
        assertThat(data.at("/products/1/orderCount").asInt()).isOne();
        assertThat(data.at("/products/0/salesAmount").asLong()).isEqualTo(1000);
        assertThat(data.at("/products/1/salesAmount").asLong()).isEqualTo(2000);
        assertThat(data.path("timeline"))
                .isEqualTo(
                        new ObjectMapper()
                                .readTree(
                                        """
                                        [
                                          {"offsetMs":0,"type":"STARTED","productName":null,"amount":null},
                                          {"offsetMs":1000,"type":"PRODUCT_CHANGED","productName":"시험 상품","amount":null},
                                          {"offsetMs":1500,"type":"ENTERED","productName":null,"amount":null},
                                          {"offsetMs":20000,"type":"CHAT_BLOCKED","productName":null,"amount":null},
                                          {"offsetMs":20000,"type":"PRODUCT_CHANGED","productName":null,"amount":null},
                                          {"offsetMs":20000,"type":"PURCHASED","productName":"A, B","amount":3000},
                                          {"offsetMs":20000,"type":"ENDED","productName":null,"amount":null}
                                        ]
                                        """));
        assertThat(company.get(path).data()).isEqualTo(data);
    }

    @Test
    @DisplayName("T-205-22 두 방송의 상품을 한 번에 사면 방송마다 그 방송의 상품과 금액만 리포트에 나온다")
    void eachBroadcastCountsItsOwn() {
        var padding = fixtures.product(companyId, 1000, 9);
        var knit = fixtures.product(companyId, 300, 9);
        Broadcast morning = fixtures.liveBroadcast(Instant.now().minusSeconds(600), padding);
        Broadcast evening = fixtures.liveBroadcast(Instant.now().minusSeconds(60), knit, padding);
        Browser buyer = Browser.as(port, fixtures.member(Role.BUYER));

        Answer ordered =
                buyer.order(
                        UUID.randomUUID(),
                        Map.of(
                                "items",
                                List.of(
                                        bought(morning, padding, 2, 1000),
                                        bought(evening, knit, 1, 300))));
        assertThat(ordered.data().path("totalAmount").asInt()).isEqualTo(2300);

        for (Broadcast broadcast : List.of(morning, evening)) {
            broadcast.end(EndReason.HOST, Instant.now());
            broadcasts.save(broadcast);
        }
        JsonNode first = report(morning);
        assertThat(first.path("orderCount").asLong()).isOne();
        assertThat(first.path("salesAmount").asLong()).isEqualTo(2000);
        assertThat(first.at("/products/0/salesAmount").asLong()).isEqualTo(2000);
        assertThat(first.at("/timeline/0/offsetMs").asLong()).isBetween(600_000L, 630_000L);
        JsonNode second = report(evening);
        assertThat(second.path("salesAmount").asLong()).isEqualTo(300);
        assertThat(second.path("products").findValuesAsText("salesAmount"))
                .as("아침 방송에서 산 패딩은 저녁 방송의 패딩에 더하지 않는다")
                .containsExactlyInAnyOrder("300", "0");
        assertThat(second.at("/timeline/0/offsetMs").asLong()).isBetween(60_000L, 90_000L);
    }

    private JsonNode report(Broadcast broadcast) {
        return Browser.as(port, companyId)
                .get("/api/broadcasts/" + broadcast.getId() + "/report")
                .data();
    }

    @Test
    @DisplayName("T-205-8 취소한 만큼만 전체와 상품별 구매 수와 금액, 시간순 기록에서 빠진다")
    void leavesOutWhatWasCanceled() {
        var padding = fixtures.product(companyId, 1000, 9);
        var knit = fixtures.product(companyId, 300, 9);
        jdbc.sql("UPDATE products SET name = '니트' WHERE id = :id").param("id", knit.id()).update();
        Broadcast live = fixtures.liveBroadcast(Instant.now(), padding, knit);
        Browser buyer = Browser.as(port, fixtures.member(Role.BUYER));
        Map<String, Object> order =
                Map.of(
                        "items",
                        List.of(bought(live, padding, 3, 1000), bought(live, knit, 1, 300)));
        long partly = buyer.order(UUID.randomUUID(), order).data().path("orderId").asLong();
        long wholly = buyer.order(UUID.randomUUID(), order).data().path("orderId").asLong();
        live.end(EndReason.HOST, Instant.now());
        broadcasts.save(live);

        JsonNode items = buyer.get("/api/orders/" + partly).data().path("items");
        Map<String, Object> canceled =
                Map.of(
                        "items",
                        List.of(
                                Map.of("orderItemId", items.at("/0/id").asLong(), "quantity", 1),
                                Map.of("orderItemId", items.at("/1/id").asLong(), "quantity", 1)));
        assertThat(
                        buyer.post(UUID.randomUUID(), "/api/orders/" + partly + "/cancel", canceled)
                                .status())
                .isEqualTo(200);
        assertThat(buyer.cancelAll(wholly).status()).isEqualTo(200);

        JsonNode data =
                Browser.as(port, companyId)
                        .get("/api/broadcasts/" + live.getId() + "/report")
                        .data();
        assertThat(data.path("orderCount").asLong()).isOne();
        assertThat(data.path("salesAmount").asLong()).isEqualTo(2000);
        assertThat(data.at("/products/0/buyerCount").asLong()).isOne();
        assertThat(data.at("/products/0/orderCount").asLong()).isOne();
        assertThat(data.at("/products/0/salesAmount").asLong()).isEqualTo(2000);
        assertThat(data.at("/products/1/buyerCount").asLong(-1)).isZero();
        assertThat(data.at("/products/1/orderCount").asLong()).isZero();
        assertThat(data.at("/products/1/salesAmount").asLong()).isZero();
        assertThat(data.path("timeline"))
                .filteredOn(entry -> entry.path("type").asText().equals("PURCHASED"))
                .singleElement()
                .satisfies(entry -> {
                    assertThat(entry.path("productName").asText()).isEqualTo("시험 상품");
                    assertThat(entry.path("amount").asInt()).isEqualTo(2000);
                });
    }

    @Test
    @DisplayName("T-94 기록이 없는 방송은 시각을 꾸며 내지 않는다")
    void emptyTimeline() {
        Broadcast live = fixtures.liveBroadcast(Instant.now());
        live.end(EndReason.TIME_LIMIT, Instant.now());
        broadcasts.save(live);
        JsonNode data =
                Browser.as(port, live.getHostId())
                        .get("/api/broadcasts/" + live.getId() + "/report")
                        .data();
        assertThat(data.path("timeline").isArray()).isTrue();
        assertThat(data.path("timeline")).isEmpty();
        assertThat(data.path("endReason").asText()).isEqualTo("TIME_LIMIT");
    }

    @Test
    @DisplayName("T-280 반복 소개는 합치고 설명을 멈춘 시간과 다른 방송의 채팅은 제외한다")
    void productSegmentsAndChats() {
        var first = fixtures.product(companyId, 1000, 1);
        var second = fixtures.product(companyId, 2000, 1);
        Instant start = Instant.ofEpochMilli(System.currentTimeMillis() - 60_000);
        Broadcast live = fixtures.liveBroadcast(start, first, second);
        events.productChanged(live, first.id(), start);
        events.productCleared(live, start.plusSeconds(2));
        events.productChanged(live, second.id(), start.plusSeconds(4));
        events.productChanged(live, first.id(), start.plusSeconds(7));
        for (long broadcast : new long[] {live.getId(), fixtures.liveBroadcast(start).getId()}) {
            jdbc.sql(
                            """
                            INSERT INTO chat_messages(broadcast_id, member_id, client_id, body, sent_at, offset_ms)
                            VALUES (:id, :member, :client, '안녕하세요', :sent, 0)
                            """)
                    .param("id", broadcast)
                    .param("member", companyId)
                    .param("client", UUID.randomUUID())
                    .param("sent", java.sql.Timestamp.from(start))
                    .update();
        }
        live.end(EndReason.HOST, start.plusSeconds(10));
        broadcasts.save(live);
        JsonNode data =
                Browser.as(port, live.getHostId())
                        .get("/api/broadcasts/" + live.getId() + "/report")
                        .data();
        assertThat(data.path("chatCount").asInt()).isOne();
        assertThat(data.at("/products/0/introducedMs").asLong()).isEqualTo(5000);
        assertThat(data.at("/products/1/introducedMs").asLong()).isEqualTo(3000);
        assertThat(data.at("/products/0/newVisitorCount").isNull()).isTrue();
        assertThat(data.at("/products/0/buyerCount").asInt(-1)).isZero();
        assertThat(data.at("/products/0/orderCount").asInt()).isZero();
    }

    @Test
    @DisplayName("T-127-1 첫 입장은 소개 시작을 포함하고 끝을 제외해 반복 소개까지 합친다")
    void countsFirstEntriesDuringIntroductions() {
        var a = fixtures.product(companyId, 1000, 1);
        var b = fixtures.product(companyId, 2000, 1);
        var c = fixtures.product(companyId, 3000, 1);
        Instant start = Instant.ofEpochMilli(System.currentTimeMillis() - 60_000);
        Broadcast live = fixtures.liveBroadcast(start, a, b, c);
        events.productChanged(live, a.id(), start.plusSeconds(1));
        events.productCleared(live, start.plusSeconds(3));
        events.productChanged(live, b.id(), start.plusSeconds(4));
        events.productChanged(live, a.id(), start.plusSeconds(6));
        events.productChanged(live, c.id(), start.plusSeconds(8));

        UUID visitor = UUID.randomUUID();
        events.entered(live, UUID.randomUUID(), null, start);
        events.entered(live, visitor, null, start.plusSeconds(1));
        events.entered(live, UUID.randomUUID(), null, start.plusSeconds(3));
        events.entered(live, UUID.randomUUID(), null, start.plusSeconds(4));
        events.entered(live, UUID.randomUUID(), null, start.plusSeconds(6));
        events.entered(live, visitor, null, start.plusSeconds(9));
        events.entered(live, UUID.randomUUID(), null, start.plusSeconds(10));
        events.entered(
                fixtures.liveBroadcast(start), UUID.randomUUID(), null, start.plusSeconds(2));
        live.end(EndReason.HOST, start.plusSeconds(10));
        broadcasts.save(live);

        JsonNode data =
                Browser.as(port, companyId)
                        .get("/api/broadcasts/" + live.getId() + "/report")
                        .data();
        assertThat(data.at("/products/0/introducedMs").asLong()).isEqualTo(4000);
        assertThat(data.at("/products/0/newVisitorCount").asInt()).isEqualTo(2);
        assertThat(data.at("/products/1/newVisitorCount").asInt()).isOne();
        assertThat(data.at("/products/2/newVisitorCount").asInt(-1)).isZero();
        assertThat(data.path("visitorCount").asInt()).isEqualTo(6);
        assertThat(data.toString()).doesNotContain(visitor.toString());
    }

    @Test
    @DisplayName("T-127-1 같은 상품의 주문이 여러 건이어도 방송별로 구매 계정을 한 번만 센다")
    void countsDistinctBuyersPerProduct() {
        var product = fixtures.product(companyId, 1000, 10);
        Instant start = Instant.now().minusSeconds(60);
        Broadcast live = fixtures.liveBroadcast(start, product);
        Broadcast other = fixtures.liveBroadcast(start, product);
        Browser first = Browser.as(port, fixtures.member(Role.BUYER));
        Browser second = Browser.as(port, fixtures.member(Role.BUYER));
        Browser third = Browser.as(port, fixtures.member(Role.BUYER));
        for (Browser buyer : List.of(first, first, second, third)) {
            Broadcast shown = buyer == third ? other : live;
            var body = Map.of("items", List.of(bought(shown, product, 2, 1000)));
            assertThat(buyer.order(UUID.randomUUID(), body).status()).isEqualTo(201);
        }
        live.end(EndReason.HOST, Instant.now());
        broadcasts.save(live);

        JsonNode data =
                Browser.as(port, companyId)
                        .get("/api/broadcasts/" + live.getId() + "/report")
                        .data();
        assertThat(data.at("/products/0/buyerCount").asInt()).isEqualTo(2);
        assertThat(data.at("/products/0/orderCount").asInt()).isEqualTo(3);
        assertThat(data.at("/products/0/salesAmount").asLong()).isEqualTo(6000);
        assertThat(data.toString()).doesNotContain("buyerId", "visitorId");
    }

    @Test
    @DisplayName("T-298-1 여러 상품에 걸친 누름과 지난 장면 재생을 방송 전체와 상품별로 따로 센다")
    void countsReactionsWithoutMultiplyingOrders() {
        var knit = fixtures.product(companyId, 1000, 5);
        var coat = fixtures.product(companyId, 2000, 5);
        var pants = fixtures.product(companyId, 3000, 5);
        Instant start = Instant.now().minusSeconds(60);
        Broadcast live = fixtures.liveBroadcast(start, knit, coat, pants);
        Broadcast other = fixtures.liveBroadcast(start, knit);
        events.productChanged(live, knit.id(), start);
        events.productChanged(live, coat.id(), start.plusSeconds(10));
        Browser viewer = Browser.visit(port);
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        var click =
                Map.of(
                        "clickId",
                        UUID.randomUUID(),
                        "visitorId",
                        a,
                        "type",
                        "PRODUCT_CLICKED",
                        "productId",
                        knit.id());
        String path = "/api/broadcasts/" + live.getId();
        assertThat(viewer.post(path + "/clicks", click).status()).isEqualTo(200);
        assertThat(viewer.post(path + "/clicks", click).status()).isEqualTo(200);
        react(viewer, live, a, "PRODUCT_CLICKED", knit.id());
        react(viewer, live, a, "PRODUCT_CLICKED", coat.id());
        react(viewer, live, b, "PRODUCT_CLICKED", knit.id());
        react(viewer, live, a, "SCENE_VIEWED", knit.id());
        react(viewer, live, a, "SCENE_VIEWED", knit.id());
        react(viewer, other, b, "SCENE_VIEWED", knit.id());
        clicks.save();

        var items = List.of(bought(live, knit, 2, 1000));
        var buyer = Browser.as(port, fixtures.member(Role.BUYER));
        assertThat(buyer.order(UUID.randomUUID(), Map.of("items", items)).status()).isEqualTo(201);
        live.end(EndReason.HOST, Instant.now());
        broadcasts.save(live);
        JsonNode data = Browser.as(port, companyId).get(path + "/report").data();
        assertThat(data.at("/productClicks/visitorCount").asInt()).isEqualTo(2);
        assertThat(data.at("/productClicks/totalCount").asInt()).isEqualTo(4);
        assertThat(data.at("/sceneViews/visitorCount").asInt()).isOne();
        assertThat(data.at("/sceneViews/totalCount").asInt()).isEqualTo(2);
        assertThat(data.at("/products/0/clickerCount").asInt()).isEqualTo(2);
        assertThat(data.at("/products/1/clickerCount").asInt()).isOne();
        assertThat(data.at("/products/2/clickerCount").asInt(-1)).isZero();
        assertThat(data.at("/products/0/sceneViewerCount").asInt()).isOne();
        assertThat(data.at("/products/1/sceneViewerCount").asInt(-1)).isZero();
        assertThat(data.at("/products/2/sceneViewerCount").asInt(-1)).isZero();
        assertThat(data.at("/products/0/buyerCount").asInt()).isOne();
        assertThat(data.at("/products/0/orderCount").asInt()).isOne();
        assertThat(data.at("/products/0/salesAmount").asLong()).isEqualTo(2000);
        assertThat(data.path("salesAmount").asLong()).isEqualTo(2000);
        assertThat(data.toString())
                .doesNotContain(
                        "PRODUCT_CLICKED",
                        "SCENE_VIEWED",
                        "visitorId",
                        "clickId",
                        a.toString(),
                        b.toString(),
                        click.get("clickId").toString());

        other.end(EndReason.HOST, Instant.now());
        broadcasts.save(other);
        JsonNode scenesOnly =
                Browser.as(port, companyId)
                        .get("/api/broadcasts/" + other.getId() + "/report")
                        .data();
        assertThat(scenesOnly.path("productClicks").isNull()).isTrue();
        assertThat(scenesOnly.at("/products/0/clickerCount").isNull()).isTrue();
        assertThat(scenesOnly.at("/sceneViews/visitorCount").asInt()).isOne();
        assertThat(scenesOnly.at("/products/0/sceneViewerCount").asInt()).isOne();
    }

    @Test
    @DisplayName("T-298-2 기록이 전혀 없으면 비우고 종료 뒤 받은 누름과 장면 보기를 독립적으로 반영한다")
    void separatesMissingReactionsFromZeroPerType() {
        var first = fixtures.product(companyId, 1000, 1);
        var second = fixtures.product(companyId, 2000, 1);
        var live = fixtures.liveBroadcast(Instant.now().minusSeconds(30), first, second);
        live.end(EndReason.HOST, Instant.now().minusSeconds(5));
        broadcasts.save(live);
        var company = Browser.as(port, companyId);
        var viewer = Browser.visit(port);
        String path = "/api/broadcasts/" + live.getId() + "/report";
        JsonNode empty = company.get(path).data();
        assertThat(empty.path("productClicks").isNull()).isTrue();
        assertThat(empty.path("sceneViews").isNull()).isTrue();
        assertThat(empty.at("/products/0/clickerCount").isNull()).isTrue();
        assertThat(empty.at("/products/0/sceneViewerCount").isNull()).isTrue();

        UUID visitor = UUID.randomUUID();
        react(viewer, live, visitor, "PRODUCT_CLICKED", second.id());
        clicks.save();
        JsonNode clicked = company.get(path).data();
        assertThat(clicked.at("/productClicks/totalCount").asInt()).isOne();
        assertThat(clicked.at("/products/0/clickerCount").asInt(-1)).isZero();
        assertThat(clicked.at("/products/1/clickerCount").asInt()).isOne();
        assertThat(clicked.path("sceneViews").isNull()).isTrue();
        assertThat(clicked.at("/products/1/sceneViewerCount").isNull()).isTrue();

        react(viewer, live, visitor, "SCENE_VIEWED", first.id());
        clicks.save();
        JsonNode both = company.get(path).data();
        assertThat(both.path("productClicks")).isEqualTo(clicked.path("productClicks"));
        assertThat(both.at("/sceneViews/totalCount").asInt()).isOne();
        assertThat(both.at("/products/0/sceneViewerCount").asInt()).isOne();
        assertThat(both.at("/products/1/sceneViewerCount").asInt(-1)).isZero();
        assertThat(both.path("timeline")).isEqualTo(empty.path("timeline"));
    }

    private void react(Browser viewer, Broadcast live, UUID visitor, String type, long product) {
        var body =
                Map.of(
                        "clickId",
                        UUID.randomUUID(),
                        "visitorId",
                        visitor,
                        "type",
                        type,
                        "productId",
                        product);
        assertThat(viewer.post("/api/broadcasts/" + live.getId() + "/clicks", body).status())
                .isEqualTo(200);
    }

    @Test
    @DisplayName("T-142 T-280 겹치는 탭과 재입장은 한 명으로 세고 첫 최고 시각을 남긴다")
    void firstPeak() {
        Instant start =
                Instant.now().minusSeconds(90).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        Broadcast live = fixtures.liveBroadcast(start);
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
        interval(live, a, 0, 10);
        interval(live, b, 3, 12);
        interval(live, b, 4, 28);
        interval(live, c, 10, 20);
        interval(live, a, 21, 25);
        interval(fixtures.liveBroadcast(start), UUID.randomUUID(), 0, 29);
        live.end(EndReason.HOST, start.plusSeconds(30));
        broadcasts.save(live);
        JsonNode data =
                Browser.as(port, live.getHostId())
                        .get("/api/broadcasts/" + live.getId() + "/report")
                        .data();
        assertThat(data.path("visitorCount").asInt()).isEqualTo(3);
        assertThat(data.at("/peak/count").asInt()).isEqualTo(2);
        assertThat(data.at("/peak/offsetMs").asLong()).isEqualTo(3000);
        assertThat(data.path("durationMs").asLong()).isEqualTo(30000);
        assertThat(data.path("averageWatchMs").asLong()).isEqualTo(49000 / 3);
        assertThat(data.path("trend"))
                .extracting(n -> n.path("count").asInt())
                .containsExactly(1, 2, 1, 2, 1, 0);
        assertThat(data.path("trend"))
                .extracting(n -> n.path("offsetMs").asLong())
                .containsExactly(0L, 3000L, 20000L, 21000L, 25000L, 28000L);
        assertThat(data.path("peak").size()).isEqualTo(2);
        assertThat(data.toString()).doesNotContain(a.toString(), b.toString(), c.toString());
    }

    @Test
    @DisplayName("T-258-1 두 시간 동안 매분 1밀리초씩 재입장해도 첫 최고점과 시청 시간을 보존한다")
    void retainsBriefPeaksAcrossTwoHours() {
        Instant start = Instant.ofEpochMilli(System.currentTimeMillis() - 7_300_000);
        Broadcast live = fixtures.liveBroadcast(start, fixtures.product(companyId, 1000, 1));
        UUID steady = UUID.randomUUID();
        interval(live, steady, 0, 7200);
        interval(live, steady, 1, 7000);
        UUID returning = UUID.randomUUID();
        events.entered(live, returning, null, start.plusMillis(59_999));
        jdbc.sql(
                        """
                        INSERT INTO viewing_intervals
                            (broadcast_id, visitor_id, playback_id, started_at, last_seen_at, left_at)
                        SELECT :id, :visitor, gen_random_uuid(), boundary - interval '1 ms', boundary, boundary
                        FROM generate_series(CAST(:first AS timestamptz), CAST(:last AS timestamptz),
                                             interval '1 minute') AS times(boundary)
                        """)
                .param("id", live.getId())
                .param("visitor", returning)
                .param("first", Timestamp.from(start.plusSeconds(60)))
                .param("last", Timestamp.from(start.plusSeconds(7200)))
                .update();
        live.end(EndReason.HOST, start.plusSeconds(7200));
        broadcasts.save(live);

        JsonNode data = report(live);
        assertThat(data.path("visitorCount").asInt()).isEqualTo(2);
        assertThat(data.at("/peak/count").asInt()).isEqualTo(2);
        assertThat(data.at("/peak/offsetMs").asLong()).isEqualTo(59_999);
        assertThat(data.path("averageWatchMs").asLong()).isEqualTo((7_200_000 + 120) / 2);
        JsonNode trend = data.path("trend");
        assertThat(trend).hasSize(241);
        for (int minute = 1; minute <= 120; minute++) {
            JsonNode spike = trend.get(2 * minute - 1);
            JsonNode after = trend.get(2 * minute);
            assertThat(spike.path("offsetMs").asLong()).isEqualTo(minute * 60_000 - 1);
            assertThat(spike.path("count").asInt()).isEqualTo(2);
            assertThat(after.path("offsetMs").asLong()).isEqualTo(minute * 60_000);
            assertThat(after.path("count").asInt(-1)).isEqualTo(minute == 120 ? 0 : 1);
        }
    }

    @Test
    @DisplayName("T-258-2 첫 입장만 남은 사람이 섞이면 상품 신규 입장만 세고 시청 추이는 비운다")
    void partialIntervalsKeepFirstEntries() {
        Instant start = Instant.ofEpochMilli(System.currentTimeMillis() - 120_000);
        var product = fixtures.product(companyId, 1000, 1);
        Broadcast live = fixtures.liveBroadcast(start, product);
        events.productChanged(live, product.id(), start);
        interval(live, UUID.randomUUID(), 0, 10);
        events.entered(live, UUID.randomUUID(), null, start.plusSeconds(1));
        live.end(EndReason.HOST, start.plusSeconds(60));
        broadcasts.save(live);

        JsonNode data = report(live);
        assertThat(data.path("visitorCount").asInt()).isEqualTo(2);
        assertThat(data.at("/products/0/newVisitorCount").asInt()).isEqualTo(2);
        assertThat(data.path("peak").isNull()).isTrue();
        assertThat(data.path("trend")).isEmpty();
        assertThat(data.path("averageWatchMs").isNull()).isTrue();
    }

    @Test
    @DisplayName("T-258-4 리포트만 gzip으로 보내고 압축을 풀면 원래 JSON과 같다")
    void compressesOnlyTheRequestedReport() throws Exception {
        Instant start = Instant.ofEpochMilli(System.currentTimeMillis() - 120_000);
        Broadcast live = fixtures.liveBroadcast(start, fixtures.product(companyId, 1000, 1));
        for (int i = 0; i < 60; i++) interval(live, UUID.randomUUID(), i, i + 10);
        live.end(EndReason.HOST, start.plusSeconds(90));
        broadcasts.save(live);

        Browser company = Browser.as(port, companyId);
        String path = "/api/broadcasts/" + live.getId();
        var plain = company.getEncoded(path + "/report", "gzip;q=0, *;q=1");
        assertThat(plain.statusCode()).isEqualTo(200);
        assertThat(plain.headers().firstValue("Content-Encoding")).isEmpty();
        assertThat(plain.headers().allValues("Vary")).contains("Accept-Encoding");
        var zipped = company.getEncoded(path + "/report", "br, GZip;q=0.8");
        assertThat(zipped.statusCode()).isEqualTo(200);
        assertThat(zipped.headers().firstValue("Content-Encoding")).contains("gzip");
        assertThat(zipped.headers().allValues("Vary")).contains("Accept-Encoding");
        assertThat(zipped.body().length).isLessThan(plain.body().length);
        try (var input = new GZIPInputStream(new ByteArrayInputStream(zipped.body()))) {
            assertThat(input.readAllBytes()).isEqualTo(plain.body());
        }

        var detail = company.getEncoded(path, "gzip");
        assertThat(detail.statusCode()).isEqualTo(200);
        assertThat(detail.headers().firstValue("Content-Encoding")).isEmpty();
    }

    private void interval(Broadcast live, UUID visitor, int from, int to) {
        Instant start = live.getStartedAt().plusSeconds(from);
        events.entered(live, visitor, null, start);
        jdbc.sql(
                        """
                        INSERT INTO viewing_intervals (broadcast_id,visitor_id,playback_id,started_at,last_seen_at,left_at)
                        VALUES (:id,:visitor,:playback,:start,:end,:end)
                        """)
                .param("id", live.getId())
                .param("visitor", visitor)
                .param("playback", UUID.randomUUID())
                .param("start", Timestamp.from(start))
                .param("end", Timestamp.from(live.getStartedAt().plusSeconds(to)))
                .update();
    }

    @Test
    @DisplayName("T-143 익명 시청자가 신호를 반복해도 퇴장 뒤에는 같은 재생이 다시 열리지 않는다")
    void tracksPlayback() {
        Browser viewer = Browser.visit(port);
        String path = "/api/broadcasts/" + id + "/entries";
        UUID visitor = UUID.randomUUID(), playback = UUID.randomUUID();
        var watch = new BroadcastController.Signal(visitor, playback, true);
        var leave = new BroadcastController.Signal(visitor, playback, false);
        assertThat(viewer.post(path, watch).status()).isEqualTo(409);
        host.post("/api/broadcasts/" + id + "/start");
        assertThat(viewer.post(path, new BroadcastController.Signal(null, playback, true)).status())
                .isEqualTo(400);
        for (var signal : new BroadcastController.Signal[] {watch, watch, leave, leave, watch}) {
            assertThat(viewer.post(path, signal).status()).isEqualTo(200);
        }
        assertThat(
                        jdbc.sql(
                                        "SELECT left_at IS NOT NULL FROM viewing_intervals WHERE broadcast_id = :id")
                                .param("id", id)
                                .query(Boolean.class)
                                .single())
                .isTrue();
        assertThat(
                        viewer.post(
                                        path,
                                        new BroadcastController.Signal(
                                                visitor, UUID.randomUUID(), true))
                                .status())
                .isEqualTo(200);
        host.post("/api/broadcasts/" + id + "/end");
        assertThat(viewer.post(path, watch).status()).isEqualTo(409);
        JsonNode data = host.get(report).data();
        assertThat(data.path("visitorCount").asInt()).isOne();
        assertThat(data.at("/peak/count").asInt()).isOne();
    }

    @Test
    @DisplayName("T-143 끊긴 시청은 마지막 신호에서 10초까지만 세고 복귀하면 새 구간을 연다")
    void expiresDisconnectedViewer() {
        Broadcast live = fixtures.liveBroadcast(Instant.now().minusSeconds(60));
        String path = "/api/broadcasts/" + live.getId() + "/entries";
        Browser viewer = Browser.visit(port);
        var signal = new BroadcastController.Signal(UUID.randomUUID(), UUID.randomUUID(), true);
        assertThat(viewer.post(path, signal).status()).isEqualTo(200);
        jdbc.sql(
                        """
                        UPDATE viewing_intervals SET started_at=now()-interval '45 seconds', last_seen_at=now()-interval '40 seconds'
                        WHERE broadcast_id=:id
                        """)
                .param("id", live.getId())
                .update();
        interval(live, UUID.randomUUID(), 35, 40);
        assertThat(viewer.post(path, signal).status()).isEqualTo(200);
        assertThat(
                        jdbc.sql(
                                        "SELECT left_at = last_seen_at + interval '10 seconds' FROM viewing_intervals WHERE visitor_id=:visitor AND left_at IS NOT NULL")
                                .param("visitor", signal.visitorId())
                                .query(Boolean.class)
                                .single())
                .isTrue();
        live.end(EndReason.HOST, Instant.now().plusSeconds(1));
        broadcasts.save(live);
        JsonNode data =
                Browser.as(port, live.getHostId())
                        .get("/api/broadcasts/" + live.getId() + "/report")
                        .data();
        assertThat(data.at("/peak/count").asInt()).isOne();
        assertThat(data.path("visitorCount").asInt()).isEqualTo(2);
    }

    private static Map<String, Object> bought(
            Broadcast broadcast, Product product, int quantity, int price) {
        return Map.of(
                "optionId",
                product.optionId(),
                "broadcastId",
                broadcast.getId(),
                "quantity",
                quantity,
                "unitPrice",
                price);
    }

    private void order(long buyer, Long broadcastId, UUID requestId, int total) {
        jdbc.sql(
                        """
                        WITH sale AS (
                            INSERT INTO orders (buyer_id, request_id, total_amount, ordered_at)
                            VALUES (:buyer, :request, :total, now())
                            ON CONFLICT (buyer_id, request_id) DO NOTHING
                            RETURNING id
                        )
                        INSERT INTO order_items (order_id, option_id, product_name, unit_price, quantity, broadcast_id, offset_ms)
                        SELECT id, :option, 'A', :total, 1, :broadcast, :offset FROM sale
                        """)
                .param("buyer", buyer)
                .param("broadcast", broadcastId, Types.BIGINT)
                .param("offset", broadcastId == null ? null : 0L, Types.BIGINT)
                .param("request", requestId)
                .param("total", total)
                .param("option", fixtures.product(companyId, total, 1).optionId())
                .update();
    }
}
