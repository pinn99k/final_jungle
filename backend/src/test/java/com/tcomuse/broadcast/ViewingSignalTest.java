package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class ViewingSignalTest {
    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private TransactionTemplate transaction;

    @Test
    @DisplayName("T-281 같은 방송에 공유 잠금이 있어도 기존 시청자의 신호를 처리한다")
    void refreshesWhileAnotherReaderHoldsTheBroadcast() {
        long id = fixtures.liveBroadcast(Instant.now().minusSeconds(30)).getId();
        String path = "/api/broadcasts/" + id + "/entries";
        Browser viewer = Browser.visit(port);
        var watch = new BroadcastController.Signal(UUID.randomUUID(), UUID.randomUUID(), true);
        assertThat(viewer.post(path, watch).status()).isEqualTo(200);
        jdbc.sql(
                        """
                        UPDATE viewing_intervals SET started_at=now()-interval '5 seconds', last_seen_at=now()-interval '5 seconds'
                        WHERE broadcast_id=:id
                        """)
                .param("id", id)
                .update();

        // 방송 행을 독점하려는 구현은 이 잠금이 풀릴 때까지 응답할 수 없다.
        transaction.executeWithoutResult(status -> {
            jdbc.sql("SELECT id FROM broadcasts WHERE id=:id FOR SHARE")
                    .param("id", id)
                    .query(Long.class)
                    .single();
            var answer =
                    CompletableFuture.supplyAsync(() -> viewer.post(path, watch))
                            .orTimeout(5, TimeUnit.SECONDS)
                            .join();
            assertThat(answer.status()).isEqualTo(200);
            assertThat(
                            jdbc.sql(
                                            """
                                            SELECT last_seen_at > started_at AND left_at IS NULL
                                            FROM viewing_intervals WHERE broadcast_id=:id
                                            """)
                                    .param("id", id)
                                    .query(Boolean.class)
                                    .single())
                    .isTrue();
        });
    }

    @Test
    @DisplayName("T-281 반복 신호와 퇴장이 겹쳐도 같은 재생은 닫히고 종료한 방송은 바뀌지 않는다")
    void concurrentLeaveAndHeartbeat() throws Exception {
        Broadcast live = fixtures.liveBroadcast(Instant.now().minusSeconds(30));
        long id = live.getId();
        String path = "/api/broadcasts/" + id;
        Browser viewer = Browser.visit(port);
        Browser host = Browser.as(port, live.getHostId());
        UUID visitor = UUID.randomUUID(), playback = UUID.randomUUID();
        var watch = new BroadcastController.Signal(visitor, playback, true);
        var leave = new BroadcastController.Signal(visitor, playback, false);
        assertThat(viewer.post(path + "/entries", watch).status()).isEqualTo(200);
        sendTogether(viewer, path + "/entries", watch, leave);
        assertThat(viewer.post(path + "/entries", watch).status()).isEqualTo(200);
        assertThat(
                        jdbc.sql(
                                        """
                                        SELECT left_at IS NOT NULL AND last_seen_at <= left_at
                                        FROM viewing_intervals WHERE broadcast_id=:id
                                        """)
                                .param("id", id)
                                .query(Boolean.class)
                                .single())
                .isTrue();
        var again = new BroadcastController.Signal(visitor, UUID.randomUUID(), true);
        assertThat(viewer.post(path + "/entries", again).status()).isEqualTo(200);
        assertThat(host.post(path + "/end").status()).isEqualTo(200);
        var report = host.get(path + "/report").data();
        assertThat(viewer.post(path + "/entries", again).status()).isEqualTo(409);
        assertThat(report.path("visitorCount").asInt()).isOne();
        assertThat(report.at("/peak/count").asInt()).isOne();
        assertThat(host.get(path + "/report").data()).isEqualTo(report);
    }

    @Test
    @DisplayName("T-281 유예가 끝난 뒤 동시에 복귀 신호가 와도 새 구간은 한 개다")
    void concurrentReturnAfterExpiry() throws Exception {
        Broadcast live = fixtures.liveBroadcast(Instant.now().minusSeconds(60));
        long id = live.getId();
        Browser viewer = Browser.visit(port);
        String path = "/api/broadcasts/" + id + "/entries";
        var watch = new BroadcastController.Signal(UUID.randomUUID(), UUID.randomUUID(), true);
        assertThat(viewer.post(path, watch).status()).isEqualTo(200);
        jdbc.sql(
                        """
                        UPDATE viewing_intervals SET started_at=now()-interval '40 seconds', last_seen_at=now()-interval '30 seconds'
                        WHERE broadcast_id=:id
                        """)
                .param("id", id)
                .update();
        sendTogether(viewer, path, watch, watch);
        assertThat(
                        jdbc.sql(
                                        """
                                        SELECT left_at IS NULL FROM viewing_intervals WHERE broadcast_id=:id ORDER BY id
                                        """)
                                .param("id", id)
                                .query(Boolean.class)
                                .list())
                .containsExactly(false, true);
        assertThat(
                        jdbc.sql(
                                        """
                                        SELECT count(*) FROM broadcast_events WHERE broadcast_id=:id AND type='ENTERED'
                                        """)
                                .param("id", id)
                                .query(Integer.class)
                                .single())
                .isOne();
    }

    private void sendTogether(
            Browser viewer, String path, BroadcastController.Signal a, BroadcastController.Signal b)
            throws Exception {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var start = new CyclicBarrier(2);
            var first =
                    executor.submit(() -> {
                        start.await();
                        return viewer.post(path, a);
                    });
            var second =
                    executor.submit(() -> {
                        start.await();
                        return viewer.post(path, b);
                    });
            assertThat(first.get(10, TimeUnit.SECONDS).status()).isEqualTo(200);
            assertThat(second.get(10, TimeUnit.SECONDS).status()).isEqualTo(200);
        }
    }
}
