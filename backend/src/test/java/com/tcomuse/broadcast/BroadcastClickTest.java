package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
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
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class BroadcastClickTest {

    private static final Duration ON_AIR = Duration.ofMinutes(30);

    private record Row(
            long productId, String type, UUID visitorId, Instant occurredAt, long offsetMs) {}

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private ModelReactions models;
    @Autowired private BroadcastClickBuffer buffer;
    @Autowired private BroadcastClickStore store;

    private Product knit;
    private Product coat;
    private Broadcast live;
    private Browser viewer;

    @BeforeEach
    void live() {
        knit = fixtures.product(39_000, 5);
        coat = fixtures.product(knit.companyId(), 90_000, 5);
        live = fixtures.liveBroadcast(Instant.now().minus(ON_AIR), knit, coat);
        viewer = Browser.visit(port);
    }

    @Test
    @DisplayName("T-320-3 AI 생방송의 등록된 3D만 허용하고 리포트 표에는 남기지 않는다")
    void modelOnlyDuringAiLive() {
        jdbc.sql("UPDATE products SET image_url = :path WHERE id=:id")
                .param("path", "/api/products/images/" + UUID.randomUUID() + "?model=1")
                .param("id", knit.id())
                .update();
        UUID visitor = UUID.randomUUID();
        assertThat(click(viewer, live, visitor, "MODEL_BACK", knit).status()).isEqualTo(404);
        jdbc.sql("UPDATE broadcasts SET ai_hosted = true WHERE id=:id")
                .param("id", live.getId())
                .update();
        assertThat(click(viewer, live, visitor, "MODEL_BACK", coat).status()).isEqualTo(404);
        for (int i = 0; i < 5; i++) {
            assertThat(click(viewer, live, UUID.randomUUID(), "MODEL_BACK", knit).status())
                    .isEqualTo(200);
        }
        assertThat(models.counts(live.getId(), Instant.now()))
                .containsExactly(new ReactionCount(knit.id(), "MODEL_BACK", 5));
        assertThat(rows(live)).isEmpty();
        jdbc.sql(
                        "UPDATE broadcasts SET status = 'ENDED', ended_at = now(), end_reason = 'HOST' WHERE id=:id")
                .param("id", live.getId())
                .update();
        assertThat(click(viewer, live, visitor, "MODEL_BACK", knit).status()).isEqualTo(404);
    }

    @Test
    @DisplayName("T-278-1 상품을 누르고 장면을 보면 방송마다 한 줄씩 남는다")
    void keepsEveryClick() {
        Broadcast other = fixtures.liveBroadcast(Instant.now().minus(ON_AIR), knit, coat);
        Browser member = Browser.as(port, fixtures.member(Role.BUYER));
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        Instant before = Instant.now();

        for (int i = 0; i < 3; i++) {
            assertThat(click(viewer, live, a, "PRODUCT_CLICKED", knit).status()).isEqualTo(200);
        }
        assertThat(click(viewer, live, a, "SCENE_VIEWED", knit).status()).isEqualTo(200);
        assertThat(click(member, live, b, "PRODUCT_CLICKED", knit).status()).isEqualTo(200);
        assertThat(click(viewer, other, a, "PRODUCT_CLICKED", coat).status()).isEqualTo(200);

        List<Row> rows = rows(live);
        assertThat(rows)
                .filteredOn(row -> row.type().equals("PRODUCT_CLICKED"))
                .extracting(Row::visitorId)
                .containsExactlyInAnyOrder(a, a, a, b);
        assertThat(rows)
                .filteredOn(row -> row.type().equals("SCENE_VIEWED"))
                .extracting(Row::visitorId)
                .containsExactly(a);
        // 이 PC와 DB의 시각은 백만분의 일 초에서 반올림이 다르다.
        assertThat(rows)
                .allSatisfy(row -> {
                    assertThat(row.productId()).isEqualTo(knit.id());
                    assertThat(row.occurredAt())
                            .isBetween(before.minusMillis(1), Instant.now().plusMillis(1));
                    assertThat(row.offsetMs())
                            .isCloseTo(
                                    Duration.between(live.getStartedAt(), row.occurredAt())
                                            .toMillis(),
                                    within(1L));
                });
        assertThat(rows(other)).extracting(Row::productId).containsExactly(coat.id());
    }

    @Test
    @DisplayName("T-278-2 잘못된 누름은 남지 않는다")
    void rejectsStrangeClicks() {
        Product elsewhere = fixtures.product(knit.companyId(), 10_000, 5);
        fixtures.liveBroadcast(Instant.now(), elsewhere);
        Broadcast scheduled =
                fixtures.scheduledBroadcast(
                        knit.companyId(), fixtures.member(Role.SHOWHOST), Instant.now());
        jdbc.sql("INSERT INTO broadcast_products VALUES (:broadcast, :product, 1)")
                .param("broadcast", scheduled.getId())
                .param("product", knit.id())
                .update();
        UUID visitor = UUID.randomUUID();

        for (String missing : List.of("clickId", "visitorId", "type", "productId")) {
            Map<String, Object> body =
                    new HashMap<>(body(UUID.randomUUID(), visitor, "PRODUCT_CLICKED", knit));
            body.remove(missing);
            assertThat(viewer.post(path(live.getId()), body).status())
                    .as("%s 없이", missing)
                    .isEqualTo(400);
        }
        assertThat(click(viewer, live, visitor, "PURCHASED", knit).status()).isEqualTo(400);
        assertThat(click(viewer, live, visitor, "PRODUCT_CLICKED", elsewhere).status())
                .isEqualTo(404);
        Object body = body(UUID.randomUUID(), visitor, "PRODUCT_CLICKED", knit);
        assertThat(viewer.post(path(999_999_999L), body).status()).isEqualTo(404);
        Answer early = click(viewer, scheduled, visitor, "PRODUCT_CLICKED", knit);
        assertThat(early.status()).isEqualTo(409);
        assertThat(early.errorCode()).isEqualTo("INVALID_STATE");

        buffer.save();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM broadcast_clicks WHERE visitor_id = :visitor")
                                .param("visitor", visitor)
                                .query(Integer.class)
                                .single())
                .isZero();
    }

    @Test
    @DisplayName("T-278-3 방송이 끝난 뒤 5분까지만 받는다")
    void fiveMinutesAfterEnd() {
        Broadcast longAgo = fixtures.liveBroadcast(Instant.now().minus(ON_AIR), knit);
        UUID visitor = UUID.randomUUID();
        endedAgo(live, Duration.ofSeconds(290));
        endedAgo(longAgo, Duration.ofSeconds(301));

        Answer inTime = click(viewer, live, visitor, "PRODUCT_CLICKED", knit);
        Answer late = click(viewer, longAgo, visitor, "PRODUCT_CLICKED", knit);

        assertThat(inTime.status()).isEqualTo(200);
        assertThat(late.status()).isEqualTo(409);
        assertThat(late.errorCode()).isEqualTo("INVALID_STATE");
        assertThat(rows(live)).hasSize(1);
        assertThat(rows(longAgo)).isEmpty();
    }

    @Test
    @DisplayName("T-278-3 켜기 전에 누른 사람이 있어도, 켜자마자 누른 것을 받는다")
    void acceptsRightAfterStart() {
        long hostId = fixtures.member(Role.SHOWHOST);
        Broadcast broadcast = fixtures.scheduledBroadcast(knit.companyId(), hostId, Instant.now());
        jdbc.sql("INSERT INTO broadcast_products VALUES (:broadcast, :product, 1)")
                .param("broadcast", broadcast.getId())
                .param("product", knit.id())
                .update();
        Browser host = Browser.as(port, hostId);
        UUID visitor = UUID.randomUUID();

        Answer early = click(viewer, broadcast, visitor, "PRODUCT_CLICKED", knit);
        assertThat(host.post("/api/broadcasts/" + broadcast.getId() + "/start").status())
                .isEqualTo(200);
        Answer started = click(viewer, broadcast, visitor, "PRODUCT_CLICKED", knit);

        assertThat(early.status()).isEqualTo(409);
        assertThat(started.status()).isEqualTo(200);
        assertThat(rows(broadcast)).hasSize(1);
    }

    @Test
    @DisplayName("T-278-4 같은 누름을 다시 보내도, 동시에 보내도 한 번만 센다")
    void countsOnce() throws Exception {
        UUID visitor = UUID.randomUUID();
        Object again = body(UUID.randomUUID(), visitor, "PRODUCT_CLICKED", knit);
        Object together = body(UUID.randomUUID(), visitor, "PRODUCT_CLICKED", knit);

        assertThat(viewer.post(path(live.getId()), again).status()).isEqualTo(200);
        assertThat(viewer.post(path(live.getId()), again).status()).isEqualTo(200);
        assertThat(rows(live)).hasSize(1);
        // 앞의 것이 저장된 뒤에 다시 와도 늘지 않는다.
        assertThat(viewer.post(path(live.getId()), again).status()).isEqualTo(200);
        assertThat(rows(live)).hasSize(1);

        int times = 8;
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            CyclicBarrier start = new CyclicBarrier(times);
            List<Future<Answer>> answers = new ArrayList<>();
            for (int i = 0; i < times; i++) {
                answers.add(
                        executor.submit(() -> {
                            start.await();
                            return viewer.post(path(live.getId()), together);
                        }));
            }
            for (Future<Answer> answer : answers) {
                assertThat(answer.get(10, TimeUnit.SECONDS).status()).isEqualTo(200);
            }
        }
        assertThat(rows(live)).hasSize(2);
    }

    @Test
    @DisplayName("T-278-5 손님이 눌러도 지금 소개하는 상품과 리포트의 시간순 목록은 그대로다")
    void doesNotChangeCurrentProduct() {
        Browser host = Browser.as(port, live.getHostId());
        String broadcast = "/api/broadcasts/" + live.getId();
        assertThat(
                        host.post(broadcast + "/current-product", Map.of("productId", knit.id()))
                                .status())
                .isEqualTo(200);

        UUID visitor = UUID.randomUUID();
        assertThat(click(viewer, live, visitor, "PRODUCT_CLICKED", coat).status()).isEqualTo(200);
        assertThat(click(viewer, live, visitor, "SCENE_VIEWED", coat).status()).isEqualTo(200);
        assertThat(rows(live)).hasSize(2);

        JsonNode seen = viewer.get(broadcast).data();
        assertThat(seen.at("/current/productId").asLong()).isEqualTo(knit.id());
        assertThat(seen.at("/products/0/introduced").asBoolean()).isTrue();
        assertThat(seen.at("/products/1/introduced").asBoolean(true)).isFalse();
        // 첫 화면의 목록에는 상품 번호가 없다. 두 상품의 가격이 달라 가격으로 가린다.
        assertThat(viewer.get("/api/broadcasts").data())
                .filteredOn(card -> card.path("id").asLong() == live.getId())
                .extracting(card -> card.at("/product/price").asInt())
                .containsExactly(knit.price());

        assertThat(host.post(broadcast + "/end").status()).isEqualTo(200);
        assertThat(host.get(broadcast + "/report").data().path("timeline"))
                .extracting(entry -> entry.path("type").asText())
                .containsExactly("PRODUCT_CHANGED", "ENDED");
    }

    @Test
    @DisplayName("T-278-7 받은 누름은 1초쯤 뒤 저절로 저장된다")
    void savesByItself() {
        assertThat(click(viewer, live, UUID.randomUUID(), "PRODUCT_CLICKED", knit).status())
                .isEqualTo(200);

        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(saved(live)).hasSize(1));
    }

    @Test
    @DisplayName("T-278-4 한 번에 저장하는 것 안에 같은 번호가 있어도 한 줄만 남는다")
    void countsOnceInOneBatch() {
        BroadcastClickStore.Row row = row(live, knit.id());

        store.addAll(List.of(row, row, row(live, coat.id())));
        store.addAll(List.of(row));

        assertThat(saved(live))
                .extracting(Row::productId)
                .containsExactlyInAnyOrder(knit.id(), coat.id());
    }

    @Test
    @DisplayName("T-278-10 DB가 거부하는 누름이 섞여도 그것만 버리고 나머지를 저장한다")
    void dropsOnlyRefusedRow() {
        buffer.add(row(live, knit.id()));
        buffer.add(row(live, 999_999_999L));
        buffer.add(row(live, coat.id()));

        assertThat(rows(live))
                .extracting(Row::productId)
                .containsExactlyInAnyOrder(knit.id(), coat.id());
    }

    private static BroadcastClickStore.Row row(Broadcast broadcast, long productId) {
        return new BroadcastClickStore.Row(
                UUID.randomUUID(),
                broadcast.getId(),
                productId,
                "PRODUCT_CLICKED",
                UUID.randomUUID(),
                Instant.now(),
                0);
    }

    private static String path(long broadcastId) {
        return "/api/broadcasts/" + broadcastId + "/clicks";
    }

    private static Map<String, Object> body(
            UUID clickId, UUID visitorId, String type, Product product) {
        return Map.of(
                "clickId", clickId.toString(),
                "visitorId", visitorId.toString(),
                "type", type,
                "productId", product.id());
    }

    private static Answer click(
            Browser browser, Broadcast broadcast, UUID visitorId, String type, Product product) {
        return browser.post(
                path(broadcast.getId()), body(UUID.randomUUID(), visitorId, type, product));
    }

    /** 모으고 있는 것까지 저장한 뒤 읽는다. */
    private List<Row> rows(Broadcast broadcast) {
        buffer.save();
        return saved(broadcast);
    }

    private List<Row> saved(Broadcast broadcast) {
        return jdbc.sql(
                        """
                        SELECT product_id, type, visitor_id, occurred_at, offset_ms
                        FROM broadcast_clicks WHERE broadcast_id = :id ORDER BY occurred_at
                        """)
                .param("id", broadcast.getId())
                .query((row, number) ->
                        new Row(
                                row.getLong("product_id"),
                                row.getString("type"),
                                row.getObject("visitor_id", UUID.class),
                                row.getTimestamp("occurred_at").toInstant(),
                                row.getLong("offset_ms")))
                .list();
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
}
