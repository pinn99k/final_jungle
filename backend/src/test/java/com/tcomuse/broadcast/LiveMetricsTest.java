package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@IntegrationTest
class LiveMetricsTest {
    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private BroadcastRepository broadcasts;
    @Autowired private ViewingService viewing;
    @Autowired private JdbcClient jdbc;
    @Autowired private ViewerCountBroadcaster counts;

    @TestConfiguration(proxyBeanMethods = false)
    static class DefaultScheduler {
        @Bean
        TaskScheduler taskScheduler() {
            return new ThreadPoolTaskScheduler();
        }
    }

    @Autowired
    @Qualifier("taskScheduler")
    private TaskScheduler defaultScheduler;

    @Test
    @DisplayName("T-461-3 시청자 수 전송은 AWS 정리 작업과 기본 스케줄러를 공유하지 않는다")
    void publishesOnDedicatedScheduler() throws Exception {
        var blocked = new CompletableFuture<Void>();
        var release = new CompletableFuture<Void>();
        // AWS를 직접 부르지 않고 기본 스케줄러의 한 스레드를 점유한다.
        defaultScheduler.schedule(
                () -> {
                    blocked.complete(null);
                    release.join();
                },
                Instant.now());
        try {
            blocked.get(5, TimeUnit.SECONDS);
            long id = fixtures.liveBroadcast(Instant.now().minusSeconds(60)).getId();
            var guest = Browser.visit(port).connect();
            guest.listenBroadcast(id);
            var tick = guest.viewerCounts.poll(9, TimeUnit.SECONDS);
            assertThat(tick).isNotNull();
            assertThat(tick.path("broadcastId").asLong()).isEqualTo(id);
        } finally {
            release.complete(null);
        }
    }

    @Test
    @DisplayName("T-461-1 비회원에게 방송별 현재 인원만 전송하며 중복 탭과 퇴장, 만료를 반영한다")
    void publicCounts() throws InterruptedException {
        long id = fixtures.liveBroadcast(Instant.now().minusSeconds(60)).getId();
        long other = fixtures.liveBroadcast(Instant.now().minusSeconds(60)).getId();
        UUID visitor = UUID.randomUUID();
        UUID tab = UUID.randomUUID();
        viewing.signal(id, visitor, tab, true);
        viewing.signal(id, visitor, UUID.randomUUID(), true);
        viewing.signal(id, UUID.randomUUID(), UUID.randomUUID(), true);
        viewing.signal(other, UUID.randomUUID(), UUID.randomUUID(), true);
        var guest = Browser.visit(port).connect();
        guest.listenBroadcast(id);
        var tick = guest.viewerCounts.poll(12, TimeUnit.SECONDS);
        assertThat(tick).isNotNull();
        assertThat(tick.path("broadcastId").asLong()).isEqualTo(id);
        assertThat(tick.path("data").size()).isEqualTo(1);
        assertThat(tick.at("/data/count").asLong()).isEqualTo(2);
        viewing.signal(id, visitor, tab, false);
        jdbc.sql(
                        """
                        UPDATE viewing_intervals SET started_at = now() - interval '30 seconds',
                            last_seen_at = now() - interval '11 seconds'
                        WHERE broadcast_id = :id AND left_at IS NULL
                        """)
                .param("id", id)
                .update();
        guest.viewerCounts.clear();
        counts.publish();
        assertThat(
                        com.tcomuse.support.LiveSocket.next(guest.viewerCounts)
                                .at("/data/count")
                                .asLong(-1))
                .isZero();
    }

    @Test
    @DisplayName("T-287-1 겹친 탭은 한 명이고 퇴장하거나 마지막 신호가 만료되면 빠진다")
    void currentViewers() {
        var show = fixtures.liveBroadcast(Instant.now().minusSeconds(60));
        long id = show.getId();
        var host = Browser.as(port, show.getHostId());
        expect(host, id, 0, 0, 0, 0);
        UUID visitor = UUID.randomUUID();
        UUID one = UUID.randomUUID();
        UUID two = UUID.randomUUID();
        viewing.signal(id, visitor, one, true);
        viewing.signal(id, visitor, two, true);
        viewing.signal(id, UUID.randomUUID(), UUID.randomUUID(), true);
        expect(host, id, 2, 0, 0, 0);
        viewing.signal(id, visitor, one, false);
        expect(host, id, 2, 0, 0, 0);
        viewing.signal(id, visitor, two, false);
        expect(host, id, 1, 0, 0, 0);
        jdbc.sql(
                        """
                        UPDATE viewing_intervals SET started_at = now() - interval '30 seconds',
                            last_seen_at = now() - interval '11 seconds'
                        WHERE broadcast_id = :id AND left_at IS NULL
                        """)
                .param("id", id)
                .update();
        expect(host, id, 0, 0, 0, 0);
    }

    @Test
    @DisplayName("T-287-1 좋아요 취소와 여러 상품 주문을 두 화면에서 같은 수로 보고 다른 방송과 분리한다")
    void totals() {
        var first = fixtures.product(10000, 20);
        var second = fixtures.product(first.companyId(), 15000, 20);
        var now = Instant.now().minusSeconds(30);
        var show = fixtures.liveBroadcast(now, first, second);
        long id = show.getId();
        long other = fixtures.liveBroadcast(now, first).getId();
        var company = Browser.as(port, first.companyId());
        var host = Browser.as(port, show.getHostId());
        var buyer = Browser.as(port, fixtures.member(Role.BUYER));
        String like = "/api/broadcasts/" + id + "/like";
        buyer.put(like);
        buyer.put(like);
        var items =
                List.of(
                        item(id, first.optionId(), 2, 10000),
                        item(id, second.optionId(), 1, 15000));
        var body = Map.of("items", items);
        UUID request = UUID.randomUUID();
        assertThat(buyer.order(request, body).status()).isEqualTo(201);
        buyer.order(request, body);
        expect(company, id, 0, 1, 1, 35000);
        expect(host, id, 0, 1, 1, 35000);
        expect(company, other, 0, 0, 0, 0);
        buyer.delete(like);
        assertThat(buyer.order(UUID.randomUUID(), body).status()).isEqualTo(201);
        expect(host, id, 0, 0, 2, 70000);
        expect(company, id, 0, 0, 2, 70000);
    }

    @Test
    @DisplayName("T-205-24 방송 중 성과에서도 취소한 만큼 빠지고, 남은 것이 없는 주문은 세지 않는다")
    void leavesOutWhatWasCanceled() {
        var product = fixtures.product(10000, 20);
        var show = fixtures.liveBroadcast(Instant.now(), product);
        var host = Browser.as(port, show.getHostId());
        var buyer = Browser.as(port, fixtures.member(Role.BUYER));
        var body = Map.of("items", List.of(item(show.getId(), product.optionId(), 2, 10000)));
        long order = buyer.order(UUID.randomUUID(), body).data().path("orderId").asLong();

        cancelOne(buyer, order);
        expect(host, show.getId(), 0, 0, 1, 10000);

        cancelOne(buyer, order);
        expect(host, show.getId(), 0, 0, 0, 0);
    }

    private static void cancelOne(Browser buyer, long order) {
        long line = buyer.get("/api/orders/" + order).data().at("/items/0/id").asLong();
        var one = Map.of("items", List.of(Map.of("orderItemId", line, "quantity", 1)));
        String path = "/api/orders/" + order + "/cancel";
        assertThat(buyer.post(UUID.randomUUID(), path, one).status()).isEqualTo(200);
    }

    private static Map<String, Object> item(long broadcast, long option, int quantity, int price) {
        return Map.of(
                "optionId", option,
                "broadcastId", broadcast,
                "quantity", quantity,
                "unitPrice", price);
    }

    @Test
    @DisplayName("T-287-2 방송을 맡긴 기업과 담당자만 조회하며 기업은 대신 방송을 끝낼 수 없다")
    void access() {
        long company = fixtures.member(Role.COMPANY);
        var show = fixtures.liveBroadcast(Instant.now(), fixtures.product(company, 1000, 2));
        String path = "/api/broadcasts/" + show.getId();
        String metrics = path + "/live-metrics";
        var owner = Browser.as(port, company);
        assertThat(owner.post(path + "/end").status()).isEqualTo(404);
        expect(owner, show.getId(), 0, 0, 0, 0);
        assertThat(Browser.visit(port).get(metrics).status()).isEqualTo(401);
        for (Role role : List.of(Role.ADMIN, Role.BUYER)) {
            assertThat(Browser.as(port, fixtures.member(role)).get(metrics).status())
                    .isEqualTo(403);
        }
        for (Role role : List.of(Role.SHOWHOST, Role.COMPANY)) {
            assertThat(Browser.as(port, fixtures.member(role)).get(metrics).status())
                    .isEqualTo(404);
        }
        assertThat(Browser.visit(port).get(path).data().toString())
                .doesNotContain("salesAmount", "orderCount", "viewerCount");
    }

    @Test
    @DisplayName("T-287-2 직접 진행하는 기업도 방송 중에만 실적을 본다")
    void onlyLive() {
        long id = fixtures.member(Role.COMPANY);
        var company = Browser.as(port, id);
        Instant now = Instant.now().minusSeconds(30);
        var show = fixtures.scheduledBroadcast(id, id, now);
        String path = "/api/broadcasts/" + show.getId() + "/live-metrics";
        assertThat(company.get(path).status()).isEqualTo(409);
        show.start(now);
        broadcasts.save(show);
        expect(company, show.getId(), 0, 0, 0, 0);
        show.end(EndReason.HOST, Instant.now());
        broadcasts.save(show);
        assertThat(company.get(path).status()).isEqualTo(409);
    }

    private void expect(
            Browser browser, long id, long viewers, long likes, long orders, long sales) {
        var answer = browser.get("/api/broadcasts/" + id + "/live-metrics");
        assertThat(answer.status()).isEqualTo(200);
        var data = answer.data();
        assertThat(data.size()).isEqualTo(4);
        assertThat(data.path("viewerCount").asLong(-1)).isEqualTo(viewers);
        assertThat(data.path("likeCount").asLong(-1)).isEqualTo(likes);
        assertThat(data.path("orderCount").asLong(-1)).isEqualTo(orders);
        assertThat(data.path("salesAmount").asLong(-1)).isEqualTo(sales);
    }
}
