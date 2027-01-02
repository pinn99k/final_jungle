package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class ShowhostTest {
    private static final String PATH = "/api/showhosts";
    private static final String ME = PATH + "/me";
    private static final Map<String, Object> INTRO =
            Map.of(
                    "career",
                    "가구 방송",
                    "videoUrl",
                    "https://youtu.be/01234ABCD56?si=discard",
                    "version",
                    0);

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private BroadcastRepository broadcasts;
    @Autowired private BroadcastEventStore events;

    @Test
    @DisplayName("T-364-1 등록과 수정은 읽은 버전으로 한 번만 되고 비운 뒤에도 버전이 남는다")
    void edit() {
        var host = Browser.as(port, fixtures.member(Role.SHOWHOST));
        assertThat(host.get(ME).data().get("version").asInt()).isZero();
        assertThat(host.put(ME, INTRO).status()).isEqualTo(200);
        assertThat(host.put(ME, INTRO).status()).isEqualTo(409);
        var saved = host.get(ME).data();
        assertThat(saved.get("videoUrl").asText())
                .isEqualTo("https://www.youtube.com/watch?v=01234ABCD56");
        assertThat(saved.get("career").asText()).isEqualTo("가구 방송");
        var changed = Map.of("career", "의자 방송", "version", 1);
        assertThat(host.put(ME, changed).status()).isEqualTo(200);
        assertThat(host.put(ME, changed).status()).isEqualTo(409);
        assertThat(host.get(ME).data().get("career").asText()).isEqualTo("의자 방송");
        assertThat(host.put(ME, Map.of("version", 2, "career", "  ")).status()).isEqualTo(200);
        var empty = host.get(ME).data();
        assertThat(empty.get("career").isNull()).isTrue();
        assertThat(empty.get("videoUrl").isNull()).isTrue();
        assertThat(empty.get("version").asInt()).isEqualTo(3);
    }

    @Test
    @DisplayName("T-364-2 잘못된 소개는 저장하지 않는다")
    void badInput() {
        var host = Browser.as(port, fixtures.member(Role.SHOWHOST));
        assertThat(host.put(ME, Map.of("career", "가".repeat(501), "version", 0)).status())
                .isEqualTo(400);
        assertThat(
                        host.put(
                                        ME,
                                        Map.of(
                                                "videoUrl",
                                                "https://youtube.com.evil.test/watch?v=01234ABCD56",
                                                "version",
                                                0))
                                .status())
                .isEqualTo(400);
        assertThat(host.put(ME, Map.of("career", "글")).status()).isEqualTo(400);
        assertThat(host.get(ME).data().get("version").asInt()).isZero();
    }

    @Test
    @DisplayName("T-364-3 로그인한 쇼호스트 본인만 쓰고 기업만 목록과 소개를 본다")
    void access() {
        long host = fixtures.member(Role.SHOWHOST);
        String detail = PATH + "/" + host;
        Browser visitor = Browser.visit(port);
        assertThat(visitor.get(ME).status()).isEqualTo(401);
        assertThat(visitor.put(ME, INTRO).status()).isEqualTo(401);
        assertThat(visitor.get(PATH).status()).isEqualTo(401);
        assertThat(visitor.get(detail).status()).isEqualTo(401);
        for (Role role : Role.values()) {
            Browser user = Browser.as(port, fixtures.member(role));
            boolean writer = role == Role.SHOWHOST;
            int read = role == Role.COMPANY ? 200 : 403;
            assertThat(user.get(PATH).status()).isEqualTo(read);
            assertThat(user.get(detail).status()).isEqualTo(read);
            assertThat(user.get(ME).status()).isEqualTo(writer ? 200 : 403);
            assertThat(user.put(ME, INTRO).status()).isEqualTo(writer ? 200 : 403);
            assertThat(user.put(detail, INTRO).status()).isEqualTo(403);
        }
        var owner = Browser.as(port, host);
        assertThat(owner.get(ME).data().get("version").asInt()).isZero();
        assertThat(owner.put(ME, INTRO).status()).isEqualTo(200);
        assertThat(visitor.get("/api/profiles/" + host).status()).isEqualTo(404);
        var company = Browser.as(port, fixtures.member(Role.COMPANY));
        JsonNode profile = company.get(detail).data();
        assertThat(profile.get("career").asText()).isEqualTo("가구 방송");
        assertThat(profile.get("hasPublicProfile").asBoolean()).isFalse();
        assertThat(profile.get("averageSales").isNull()).isTrue();
        assertThat(profile.size()).isEqualTo(9);
        assertThat(company.get(PATH + "/" + fixtures.member(Role.BUYER)).status()).isEqualTo(404);
    }

    @Test
    @DisplayName("T-364-4 다른 기업의 방송을 빼고 주문 없는 방송과 이력 없음을 구분한다")
    void performance() {
        long company = fixtures.member(Role.COMPANY);
        long host = fixtures.member(Role.SHOWHOST);
        long zero = fixtures.member(Role.SHOWHOST);
        long fresh = fixtures.member(Role.SHOWHOST);
        long other = fixtures.member(Role.COMPANY);
        sold(company, host, 3000);
        ended(company, host);
        ended(company, zero);
        sold(other, host, 7000);
        ended(other, fresh);
        Browser viewer = Browser.as(port, company);
        var list = viewer.get(PATH).data();
        var ids =
                StreamSupport.stream(list.spliterator(), false)
                        .map(row -> row.get("id").asLong())
                        .toList();
        assertThat(ids).containsSubsequence(host, zero, fresh).doesNotContain(company);
        JsonNode summary = list.get(ids.indexOf(host));
        assertThat(summary.size()).isEqualTo(6);
        assertThat(summary.get("broadcastCount").asLong()).isEqualTo(2);
        assertThat(summary.get("recordedCount").asLong()).isOne();
        assertThat(summary.get("averageVisitors").asDouble()).isEqualTo(1.0);
        assertThat(summary.get("averageSales").asLong()).isEqualTo(1500);
        assertThat(list.get(ids.indexOf(zero)).get("averageVisitors").isNull()).isTrue();
        assertThat(list.get(ids.indexOf(zero)).get("averageSales").asLong(-1)).isZero();
        assertThat(list.get(ids.indexOf(fresh)).get("averageSales").isNull()).isTrue();
        assertThat(viewer.get(PATH + "?name=" + host).data().get(0)).isEqualTo(summary);
        assertThat(viewer.get(PATH + "?name=no-such-" + UUID.randomUUID()).data()).isEmpty();
        assertThat(viewer.get(PATH + "/" + host).data().get("averageSales").asLong())
                .isEqualTo(1500);
        assertThat(
                        Browser.as(port, other)
                                .get(PATH + "/" + host)
                                .data()
                                .get("averageSales")
                                .asLong())
                .isEqualTo(7000);
        var live = fixtures.scheduledBroadcast(company, host, Instant.now());
        live.start(Instant.now());
        broadcasts.save(live);
        assertThat(viewer.get(PATH + "/" + host).data().get("hasPublicProfile").asBoolean())
                .isTrue();
        assertThat(viewer.get("/api/profiles/" + host).data().has("career")).isFalse();
    }

    private void ended(long company, long host) {
        Instant at = Instant.now().minusSeconds(15);
        var show = fixtures.scheduledBroadcast(company, host, at);
        show.start(at);
        show.end(EndReason.HOST, Instant.now());
        broadcasts.save(show);
    }

    private void sold(long company, long host, int price) {
        Instant at = Instant.now().minusSeconds(15);
        var product = fixtures.product(company, price, 3);
        var show = fixtures.scheduledBroadcast(company, host, at);
        show.start(at);
        broadcasts.save(show);
        jdbc.sql("INSERT INTO broadcast_products VALUES (:show,:item,1)")
                .param("show", show.getId())
                .param("item", product.id())
                .update();
        events.entered(show, UUID.randomUUID(), null, at);
        var item =
                Map.of(
                        "optionId",
                        product.optionId(),
                        "broadcastId",
                        show.getId(),
                        "quantity",
                        1,
                        "unitPrice",
                        price);
        var placed =
                Browser.as(port, fixtures.member(Role.BUYER))
                        .order(UUID.randomUUID(), Map.of("items", List.of(item)));
        assertThat(placed.status()).isEqualTo(201);
        show.end(EndReason.HOST, Instant.now());
        broadcasts.save(show);
    }
}
