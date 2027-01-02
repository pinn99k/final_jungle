package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.auth.Role;
import com.tcomuse.broadcast.VideoChannels.Channel;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;

/** S3 대신 가짜 녹화를 쓴다. 진짜 녹화가 나오는지는 T-59에서 손으로 본다. */
@IntegrationTest
@Import(SceneTest.FakeConfig.class)
class SceneTest {

    private static final int PIECE_SECONDS = 2;

    static class FakeRecordings implements Recordings {

        private volatile Instant startedAt;
        private volatile int seconds;
        private volatile boolean broken;
        private volatile Runnable duringRead;

        @Override
        public List<Recording> findAll(String channelArn) {
            if (duringRead != null) duringRead.run();
            if (broken) {
                throw new IllegalStateException("S3가 답하지 않음");
            }
            StringBuilder text = new StringBuilder("#EXTM3U\n");
            IntStream.range(0, seconds / PIECE_SECONDS)
                    .forEach(i -> text.append("#EXTINF:2.0,\n").append(i).append(".ts\n"));
            URI at = URI.create("https://cdn.test/" + channelArn + "/v.m3u8");
            return List.of(new Recording(startedAt, at, text.toString()));
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FakeConfig {

        @Bean
        @Primary
        FakeRecordings fakeRecordings() {
            return new FakeRecordings();
        }
    }

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private BroadcastEventStore events;
    @Autowired private BroadcastVideoStore videos;
    @Autowired private BroadcastRepository broadcasts;
    @Autowired private FakeRecordings recordings;
    @Autowired private JdbcClient jdbc;

    private Instant startedAt;
    private Broadcast broadcast;
    private Product knit;
    private Product padding;
    private Product coat;

    /** 20분째인 방송. 니트는 10초, 패딩은 3분 20초에 소개했고 10분에 니트로 돌아왔다. 코트는 소개하지 않았다. */
    @BeforeEach
    void twentyMinutesIn() {
        knit = fixtures.product(39_000, 5);
        padding = fixtures.product(knit.companyId(), 90_000, 5);
        coat = fixtures.product(knit.companyId(), 120_000, 5);
        startedAt = Instant.now().minusSeconds(1200).truncatedTo(ChronoUnit.MILLIS);
        broadcast = fixtures.liveBroadcast(startedAt, knit, padding, coat);
        long id = broadcast.getId();
        videos.add(id, new Channel("channel-" + id, "key-" + id, "in", "https://live.test"));
        show(knit, 10);
        show(padding, 200);
        show(knit, 600);
        // T-373-11, T-391-2는 기존 공개 목차가 있는 다시보기로 검사한다.
        jdbc.sql(
                        """
                        INSERT INTO timeline_marks(broadcast_id,product_id,offset_ms,topic,expires_at,manual)
                        SELECT broadcast_id,product_id,offset_ms,'상품 소개',occurred_at+interval '7 days',true
                        FROM broadcast_events WHERE broadcast_id=:id AND type='PRODUCT_CHANGED' AND product_id IS NOT NULL
                        """)
                .param("id", id)
                .update();
        recordings.startedAt = startedAt;
        recordings.seconds = 1190;
        recordings.broken = false;
        recordings.duringRead = null;
    }

    @Test
    @DisplayName("T-56 20분에 들어와도 패딩을 소개한 3분 20초부터 다음 상품 앞까지 본다")
    void findsScene() throws Exception {
        Answer answer = scene(padding);

        assertThat(answer.status()).isEqualTo(200);
        assertThat(answer.data().path("offsetMs").asLong()).isEqualTo(200_000);
        HttpResponse<String> playlist = fetch(answer.data().path("url").asText());
        assertThat(playlist.headers().firstValue("Content-Type").orElseThrow())
                .startsWith("application/vnd.apple.mpegurl");
        List<String> pieces =
                playlist.body().lines().filter(line -> line.startsWith("https://")).toList();
        assertThat(pieces).hasSize(200);
        assertThat(pieces.getFirst())
                .isEqualTo("https://cdn.test/channel-" + broadcast.getId() + "/100.ts");
        assertThat(pieces.getLast()).endsWith("/299.ts");
    }

    @Test
    @DisplayName("T-56 여러 번 소개한 상품은 가장 길게 소개한 장면이 나온다")
    void picksLongest() {
        assertThat(scene(knit).data().path("offsetMs").asLong()).isEqualTo(600_000);

        show(padding, 1195);
        assertThat(scene(padding).data().path("offsetMs").asLong())
                .as("방금 잠깐 다시 소개했다")
                .isEqualTo(200_000);
    }

    @Test
    @DisplayName("T-92 설명을 끝냈으면 다음 상품을 소개하기 전이어도 장면이 거기서 끝난다")
    void stopsWhereFinished() throws Exception {
        show(coat, 1100);
        events.productCleared(broadcast, startedAt.plusSeconds(1130));

        List<String> pieces =
                fetch(scene(coat).data().path("url").asText())
                        .body()
                        .lines()
                        .filter(line -> line.startsWith("https://"))
                        .toList();

        assertThat(pieces).hasSize(15);
        assertThat(pieces.getLast()).endsWith("/564.ts");
    }

    @Test
    @DisplayName("T-57 소개하지 않은 상품과 아직 녹화되지 않은 장면은 까닭을 알리고 열지 않는다")
    void tellsWhyNot() {
        assertThat(scene(coat).errorCode()).isEqualTo("NOT_INTRODUCED");

        show(coat, 1186);
        assertThat(scene(coat).errorCode()).isEqualTo("SCENE_NOT_READY");
        recordings.seconds = 1192;
        assertThat(scene(coat).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("T-57 없는 상품, 끝난 방송, S3가 멈춘 때를 구분해 알린다")
    void tellsOtherFailures() {
        assertThat(scene(fixtures.product(10_000, 1)).status()).isEqualTo(404);

        recordings.broken = true;
        assertThat(scene(padding).errorCode()).isEqualTo("VIDEO_UNAVAILABLE");
        recordings.broken = false;

        Broadcast now = broadcasts.findById(broadcast.getId()).orElseThrow();
        now.end(EndReason.HOST, Instant.now());
        broadcasts.save(now);
        assertThat(scene(padding).errorCode()).isEqualTo("INVALID_STATE");
    }

    @Test
    @DisplayName("T-57 방송을 읽으면 어느 상품을 소개했는지 안다")
    void marksIntroduced() {
        assertThat(
                        Browser.visit(port)
                                .get("/api/broadcasts/" + broadcast.getId())
                                .data()
                                .path("products")
                                .findValuesAsText("introduced"))
                .containsExactly("true", "true", "false");
    }

    @Test
    @DisplayName("T-373-2 정상 종료 뒤에는 채널을 정리해도 비회원이 회차를 골라 본다")
    void replayAfterClose() throws Exception {
        String path = "/api/broadcasts/" + broadcast.getId() + "/scenes/" + knit.id();
        Browser guest = Browser.visit(port);
        broadcast.end(EndReason.HOST, Instant.now());
        broadcasts.save(broadcast);
        videos.markClosed(broadcast.getId());
        Answer first = guest.get(path + "?atMs=10000");
        assertThat(first.status()).isEqualTo(200);
        assertThat(fetch(first.data().path("url").asText()).body())
                .contains("/5.ts")
                .doesNotContain("/100.ts");
        assertThat(guest.get(path + "?atMs=600000").status()).isEqualTo(200);
        assertThat(guest.get(path + "?atMs=200000").errorCode()).isEqualTo("NOT_INTRODUCED");
        assertThat(guest.get(path + "?atMs=10001").errorCode()).isEqualTo("NOT_INTRODUCED");
        assertThat(broadcast.publicReplayAt(broadcast.getEndedAt().plusSeconds(604799))).isTrue();
        assertThat(broadcast.publicReplayAt(broadcast.getEndedAt().plusSeconds(604800))).isFalse();
    }

    @Test
    @DisplayName("T-373-3 강제 종료하면 앞서 받은 재생 목록 주소도 닫는다")
    void blockedAfterForcedEnd() throws Exception {
        String path =
                "/api/broadcasts/" + broadcast.getId() + "/scenes/" + padding.id() + "?atMs=200000";
        Answer before = Browser.visit(port).get(path);
        assertThat(before.status()).isEqualTo(200);
        broadcast.end(EndReason.OPERATOR, Instant.now());
        broadcasts.save(broadcast);
        assertThat(Browser.visit(port).get(path).errorCode()).isEqualTo("INVALID_STATE");
        assertThat(fetch(before.data().path("url").asText()).statusCode()).isEqualTo(409);
    }

    @Test
    @DisplayName("T-373-11 시간 만료 후 준비 중과 재생 가능을 구별하고 빈 구간을 열지 않는다")
    void timeLimit() {
        broadcast.end(EndReason.TIME_LIMIT, Instant.now());
        broadcasts.save(broadcast);
        videos.markClosed(broadcast.getId());
        String path = "/api/broadcasts/" + broadcast.getId();
        var guest = Browser.visit(port);
        recordings.seconds = 0;
        assertThat(guest.get(path + "/timeline").data().path("availability").asText())
                .isEqualTo("PREPARING");
        recordings.seconds = 560;
        var data = guest.get(path + "/timeline").data();
        assertThat(data.path("availability").asText()).isEqualTo("READY");
        assertThat(data.path("marks").size()).isEqualTo(2);
        assertThat(guest.get(path + "/scenes/" + knit.id() + "?atMs=600000").errorCode())
                .isEqualTo("SCENE_NOT_READY");
        assertThat(guest.get(path + "/scenes/" + padding.id() + "?atMs=200000").status())
                .isEqualTo(200);
    }

    @Test
    @DisplayName("T-398-1 소개가 없어도 비회원이 시작부터 종료까지 녹화된 부분만 본다")
    void fullReplayWithoutMarks() throws Exception {
        Broadcast unmarked = fixtures.liveBroadcast(startedAt, coat);
        long id = unmarked.getId();
        videos.add(id, new Channel("full-" + id, "full-key-" + id, "in", "https://live.test"));
        unmarked.end(EndReason.HOST, startedAt.plusSeconds(60));
        broadcasts.save(unmarked);
        videos.markClosed(id);
        String path = "/api/broadcasts/" + id;
        Browser guest = Browser.visit(port);
        recordings.startedAt = startedAt.minusSeconds(2);
        var timeline = guest.get(path + "/timeline").data();
        assertThat(timeline.path("marks")).isEmpty();
        assertThat(timeline.path("availability").asText()).isEqualTo("READY");
        assertThat(timeline.at("/replay/durationMs").asLong()).isEqualTo(60_000);
        String url = timeline.at("/replay/url").asText();
        assertThat(url).isEqualTo(path + "/scenes/full/playlist.m3u8");
        var response = fetch(url);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertThat(response.body())
                .containsSubsequence("/1.ts", "/30.ts", "#EXT-X-ENDLIST")
                .doesNotContain("/0.ts", "/31.ts");

        // 첫 조각은 시작 1초 전, 마지막 조각은 종료 1초 뒤까지 걸친다.
        recordings.startedAt = startedAt.minusSeconds(1);
        assertThat(guest.get(path + "/timeline").data().at("/replay/durationMs").asLong())
                .isEqualTo(58_000);
        assertThat(fetch(url).body())
                .containsSubsequence("/1.ts", "/29.ts", "#EXT-X-ENDLIST")
                .doesNotContain("/0.ts", "/30.ts");
    }

    @Test
    @DisplayName("T-398-1 녹화가 끝까지 도착해도 온전히 공개할 조각이 없으면 다시보기가 없다")
    void shortReplay() {
        Broadcast brief = fixtures.liveBroadcast(startedAt, coat);
        long id = brief.getId();
        videos.add(id, new Channel("brief-" + id, "brief-key-" + id, "in", "https://live.test"));
        brief.end(EndReason.HOST, startedAt.plusSeconds(2));
        broadcasts.save(brief);
        videos.markClosed(id);
        String path = "/api/broadcasts/" + id;
        String url = path + "/scenes/full/playlist.m3u8";
        Browser guest = Browser.visit(port);
        recordings.startedAt = startedAt.minusSeconds(1);
        recordings.seconds = 2;
        assertThat(guest.get(path + "/timeline").data().path("availability").asText())
                .isEqualTo("PREPARING");
        assertThat(guest.get(url).errorCode()).isEqualTo("SCENE_NOT_READY");
        recordings.seconds = 4;
        var timeline = guest.get(path + "/timeline").data();
        assertThat(timeline.path("availability").asText()).isEqualTo("NONE");
        assertThat(timeline.path("replay").isObject()).isFalse();
        assertThat(guest.get(url).errorCode()).isEqualTo("INVALID_STATE");
    }

    @Test
    @DisplayName("T-398-2 라이브는 차단하고 시간 만료 뒤 준비·실패·삭제를 구별한다")
    void fullReplayAvailability() throws Exception {
        String path = "/api/broadcasts/" + broadcast.getId();
        String url = path + "/scenes/full/playlist.m3u8";
        Browser guest = Browser.visit(port);
        assertThat(guest.get(path + "/timeline").data().path("replay").isObject()).isFalse();
        assertThat(fetch(url).statusCode()).isEqualTo(409);
        broadcast.end(EndReason.TIME_LIMIT, Instant.now());
        broadcasts.save(broadcast);
        recordings.seconds = 0;
        assertThat(guest.get(url).errorCode()).isEqualTo("SCENE_NOT_READY");
        recordings.broken = true;
        assertThat(guest.get(url).errorCode()).isEqualTo("VIDEO_UNAVAILABLE");
        recordings.broken = false;
        recordings.seconds = 1190;
        assertThat(guest.get(path + "/timeline").data().at("/replay/url").asText()).isEqualTo(url);
        assertThat(fetch(url).body()).containsSubsequence("/0.ts", "/100.ts", "/594.ts");
        assertThat(Browser.as(port, broadcast.getHostId()).delete(path + "/replay").status())
                .isEqualTo(200);
        assertThat(fetch(url).statusCode()).isEqualTo(409);
        assertThat(guest.get(path + "/timeline").data().path("replay").isObject()).isFalse();
    }

    @Test
    @DisplayName("T-391-1 진행자만 자기 방송을 지우고, 앞서 받아 둔 재생 목록도 닫는다")
    void deleteOwnReplay() throws Exception {
        long id = broadcast.getId();
        String path = "/api/broadcasts/" + id;
        String replay = path + "/replay";
        String scene = path + "/scenes/" + knit.id() + "?atMs=10000";
        broadcast.end(EndReason.HOST, Instant.now());
        broadcasts.save(broadcast);
        videos.markClosed(id);
        Browser guest = Browser.visit(port);
        Browser host = Browser.as(port, broadcast.getHostId());
        Browser company = Browser.as(port, knit.companyId());
        Browser admin = Browser.as(port, fixtures.member(Role.ADMIN));
        assertThat(guest.delete(replay).status()).isEqualTo(401);
        assertThat(Browser.as(port, fixtures.member(Role.BUYER)).delete(replay).status())
                .isEqualTo(403);
        assertThat(Browser.as(port, fixtures.member(Role.SHOWHOST)).delete(replay).status())
                .isEqualTo(404);
        assertThat(company.delete(replay).status()).isEqualTo(404);
        assertThat(host.deleteWithoutCsrf(replay).status()).isEqualTo(403);
        assertThat(host.get("/api/broadcasts/mine").data().at("/0/replay").asText())
                .isEqualTo("DELETABLE");
        assertThat(company.get("/api/broadcasts/mine").data().at("/0/replay").asText())
                .isEqualTo("NONE");
        assertThat(admin.get("/api/admin/broadcasts/ended").data().at("/0/replay").asText())
                .isEqualTo("DELETABLE");
        String playlist = guest.get(scene).data().path("url").asText();
        assertThat(fetch(playlist).statusCode()).isEqualTo(200);
        var report = host.get(path + "/report");
        assertThat(report.status()).isEqualTo(200);

        assertThat(host.delete(replay).status()).isEqualTo(200);
        assertThat(guest.get(path + "/timeline").data().path("availability").asText())
                .isEqualTo("NONE");
        assertThat(guest.get(path + "/timeline").data().path("marks")).isEmpty();
        assertThat(guest.get(scene).errorCode()).isEqualTo("INVALID_STATE");
        assertThat(fetch(playlist).statusCode()).isEqualTo(409);
        assertThat(host.get(path + "/report").data()).isEqualTo(report.data());
        assertThat(host.get("/api/broadcasts/mine").data().at("/0/replay").asText())
                .isEqualTo("DELETED");
        assertThat(admin.get("/api/admin/broadcasts/ended").data().at("/0/replay").asText())
                .isEqualTo("DELETED");
        var same = broadcasts.findById(id).orElseThrow();
        assertThat(same.getEndReason()).isEqualTo(EndReason.HOST);
        assertThat(same.getEndedAt())
                .isCloseTo(
                        broadcast.getEndedAt(),
                        org.assertj.core.api.Assertions.within(1, ChronoUnit.MILLIS));
    }

    @Test
    @DisplayName("T-391-1 기업이 직접 진행한 방송과 운영자가 내린 방송을 따로 처리한다")
    void companyOrAdmin() {
        long company = knit.companyId();
        Broadcast direct = fixtures.scheduledBroadcast(company, company, startedAt);
        direct.start(startedAt);
        direct.end(EndReason.HOST, Instant.now());
        broadcasts.save(direct);
        videos.add(
                direct.getId(),
                new Channel(
                        "self-" + direct.getId(),
                        "self-key-" + direct.getId(),
                        "in",
                        "https://live.test"));
        broadcast.end(EndReason.HOST, Instant.now());
        broadcasts.save(broadcast);
        String path = "/api/broadcasts/" + broadcast.getId();
        Browser admin = Browser.as(port, fixtures.member(Role.ADMIN));
        assertThat(admin.delete(path + "/replay").status()).isEqualTo(200);
        assertThat(admin.delete("/api/broadcasts/0/replay").status()).isEqualTo(404);
        assertThat(broadcasts.findById(direct.getId()).orElseThrow().replayDeleted()).isFalse();
        assertThat(
                        Browser.as(port, company)
                                .delete("/api/broadcasts/" + direct.getId() + "/replay")
                                .status())
                .isEqualTo(200);
        assertThat(broadcasts.findById(direct.getId()).orElseThrow().replayDeleted()).isTrue();
    }

    @Test
    @DisplayName("T-391-2 준비 중인 녹화를 동시에 지워도 삭제 시각이 한 번만 기록된다")
    void deleteWhilePreparing() throws Exception {
        long id = broadcast.getId();
        String path = "/api/broadcasts/" + id;
        String replay = path + "/replay";
        Browser admin = Browser.as(port, fixtures.member(Role.ADMIN));
        Browser host = Browser.as(port, broadcast.getHostId());
        broadcast.end(EndReason.TIME_LIMIT, Instant.now());
        broadcasts.save(broadcast);
        recordings.seconds = 0;
        assertThat(host.get(path + "/timeline").data().path("availability").asText())
                .isEqualTo("PREPARING");
        var first = CompletableFuture.supplyAsync(() -> admin.delete(replay));
        var second = CompletableFuture.supplyAsync(() -> host.delete(replay));
        assertThat(first.get(10, TimeUnit.SECONDS).status()).isEqualTo(200);
        assertThat(second.get(10, TimeUnit.SECONDS).status()).isEqualTo(200);
        var at = deletedAt(id);
        assertThat(at).isNotNull();
        recordings.seconds = 1190;
        assertThat(admin.delete(replay).status()).isEqualTo(200);
        assertThat(deletedAt(id)).isEqualTo(at);
        assertThat(host.get(path + "/timeline").data().path("availability").asText())
                .isEqualTo("NONE");
        assertThat(host.get(path + "/scenes/" + knit.id() + "?atMs=10000").status()).isEqualTo(409);
    }

    private static String visibility(long id) {
        return "/api/admin/broadcasts/" + id + "/replay-visibility";
    }

    private static final Map<String, String> HIDE = Map.of("visibility", "PRIVATE");
    private static final Map<String, String> PUBLISH = Map.of("visibility", "PUBLIC");

    @Test
    @DisplayName("T-420-1 운영자만 비공개로 바꾸고 기존 주소로 전체 영상과 상품 장면을 검토하거나 재공개한다")
    void privateReplay() {
        long id = broadcast.getId();
        broadcast.end(EndReason.TIME_LIMIT, Instant.now());
        broadcasts.save(broadcast);
        videos.markClosed(id);
        Browser admin = Browser.as(port, fixtures.member(Role.ADMIN));
        Browser guest = Browser.visit(port);
        Browser host = Browser.as(port, broadcast.getHostId());
        Browser company = Browser.as(port, knit.companyId());
        Browser buyer = Browser.as(port, fixtures.member(Role.BUYER));
        String path = "/api/broadcasts/" + id;
        String timeline = path + "/timeline";
        String item = path + "/scenes/" + knit.id() + "?atMs=10000";
        String full = guest.get(timeline).data().at("/replay/url").asText();
        String clip = guest.get(item).data().path("url").asText();
        assertThat(guest.get(full).status()).isEqualTo(200);
        assertThat(guest.get(clip).status()).isEqualTo(200);
        String change = visibility(id);
        assertThat(guest.put(change, HIDE).status()).isEqualTo(401);
        for (Browser member : List.of(host, company, buyer))
            assertThat(member.put(change, HIDE).status()).isEqualTo(403);
        assertThat(admin.put(change, HIDE).status()).isEqualTo(200);
        assertThat(admin.put(change, HIDE).status()).isEqualTo(200);
        assertThat(admin.put(change, Map.of()).status()).isEqualTo(400);
        assertThat(admin.put(change, Map.of("visibility", 0)).status()).isEqualTo(400);
        assertThat(admin.put(change, Map.of("visibility", "PUBLISH")).status()).isEqualTo(400);
        for (Browser member : List.of(guest, buyer, company, host)) {
            var result = member.get(timeline).data();
            assertThat(result.path("availability").asText()).isEqualTo("NONE");
            assertThat(result.path("marks")).isEmpty();
            assertThat(result.path("replay").isNull()).isTrue();
            assertThat(member.get(full).status()).isEqualTo(409);
            assertThat(member.get(item).status()).isEqualTo(409);
            assertThat(member.get(clip).status()).isEqualTo(409);
        }
        assertThat(host.put(change, PUBLISH).status()).isEqualTo(403);
        assertThat(admin.get(timeline).data().at("/replay/url").asText()).isEqualTo(full);
        assertThat(admin.get(item).data().path("url").asText()).isEqualTo(clip);
        assertThat(admin.get(full).status()).isEqualTo(200);
        assertThat(admin.get(clip).status()).isEqualTo(200);
        assertThat(admin.put(change, PUBLISH).status()).isEqualTo(200);
        assertThat(guest.get(full).status()).isEqualTo(200);
        assertThat(guest.get(clip).status()).isEqualTo(200);
        assertThat(admin.put(change, HIDE).status()).isEqualTo(200);
        assertThat(host.delete(path + "/replay").status()).isEqualTo(200);
        assertThat(admin.put(change, PUBLISH).status()).isEqualTo(409);
        assertThat(admin.get(full).status()).isEqualTo(409);
        assertThat(admin.get(clip).status()).isEqualTo(409);
        assertThat(admin.get(timeline).data().path("availability").asText()).isEqualTo("NONE");
    }

    @Test
    @DisplayName("T-420-2 녹화 목록을 읽던 중 비공개로 전환하면 목차와 재생 주소를 반환하지 않는다")
    void hiddenDuringRead() {
        long id = broadcast.getId();
        broadcast.end(EndReason.HOST, Instant.now());
        broadcasts.save(broadcast);
        Browser guest = Browser.visit(port);
        Browser admin = Browser.as(port, fixtures.member(Role.ADMIN));
        String path = "/api/broadcasts/" + id;
        recordings.duringRead =
                () -> assertThat(admin.put(visibility(id), HIDE).status()).isEqualTo(200);
        try {
            assertThat(guest.get(path + "/timeline").data().path("availability").asText())
                    .isEqualTo("NONE");
            for (String endpoint :
                    List.of(
                            "/scenes/full/playlist.m3u8",
                            "/scenes/" + knit.id() + "/playlist.m3u8?atMs=10000")) {
                assertThat(admin.put(visibility(id), PUBLISH).status()).isEqualTo(200);
                assertThat(guest.get(path + endpoint).status()).isEqualTo(409);
            }
        } finally {
            recordings.duringRead = null;
        }
    }

    @Test
    @DisplayName("T-420-2 준비 중에 숨긴 뒤 녹화가 도착해도 운영자만 보고 재공개와 삭제가 겹치면 삭제가 남는다")
    void deleteDuringPublish() throws Exception {
        long id = broadcast.getId();
        broadcast.end(EndReason.HOST, Instant.now());
        broadcasts.save(broadcast);
        Browser admin = Browser.as(port, fixtures.member(Role.ADMIN));
        Browser host = Browser.as(port, broadcast.getHostId());
        String path = "/api/broadcasts/" + id;
        recordings.seconds = 0;
        assertThat(admin.put(visibility(id), HIDE).status()).isEqualTo(200);
        assertThat(admin.get(path + "/timeline").data().path("availability").asText())
                .isEqualTo("PREPARING");
        recordings.seconds = 1190;
        String playlist = path + "/scenes/full/playlist.m3u8";
        assertThat(host.get(playlist).status()).isEqualTo(409);
        assertThat(admin.get(playlist).status()).isEqualTo(200);
        var publish = CompletableFuture.supplyAsync(() -> admin.put(visibility(id), PUBLISH));
        var delete = CompletableFuture.supplyAsync(() -> host.delete(path + "/replay"));
        assertThat(publish.get(10, TimeUnit.SECONDS).status()).isIn(200, 409);
        assertThat(delete.get(10, TimeUnit.SECONDS).status()).isEqualTo(200);
        assertThat(admin.get(playlist).status()).isEqualTo(409);
        assertThat(admin.put(visibility(id), PUBLISH).status()).isEqualTo(409);
        assertThat(deletedAt(id)).isNotNull();
    }

    @Test
    @DisplayName("T-420-2 비공개 기간에도 종료 시각에서 7일이 지나면 운영자의 조회와 재공개도 막는다")
    void hiddenReplayExpires() {
        long id = broadcast.getId();
        broadcast.end(EndReason.TIME_LIMIT, Instant.now());
        broadcasts.save(broadcast);
        Browser admin = Browser.as(port, fixtures.member(Role.ADMIN));
        assertThat(admin.put(visibility(id), HIDE).status()).isEqualTo(200);
        jdbc.sql(
                        """
                        UPDATE broadcasts SET started_at = started_at - interval '7 days',
                            ended_at = ended_at - interval '7 days' WHERE id=:id
                        """)
                .param("id", id)
                .update();
        assertThat(admin.put(visibility(id), PUBLISH).status()).isEqualTo(409);
        assertThat(
                        admin.get("/api/broadcasts/" + id + "/timeline")
                                .data()
                                .path("availability")
                                .asText())
                .isEqualTo("NONE");
        assertThat(admin.get("/api/broadcasts/" + id + "/scenes/full/playlist.m3u8").status())
                .isEqualTo(409);
        assertThat(
                        admin.get(
                                        "/api/admin/broadcasts/ended?paged=true&visibility=PRIVATE&q=%23"
                                                + id)
                                .data()
                                .path("broadcasts"))
                .isEmpty();
    }

    @Test
    @DisplayName("T-420-2 방송 중 장면의 녹화 조회가 끝나기 전에 운영자가 강제 종료하면 영상 주소를 차단한다")
    void operatorEndedDuringRead() {
        long id = broadcast.getId();
        Browser admin = Browser.as(port, fixtures.member(Role.ADMIN));
        String path = "/api/broadcasts/" + id + "/scenes/" + knit.id() + "/playlist.m3u8";
        recordings.duringRead =
                () ->
                        assertThat(
                                        admin.post(
                                                        "/api/admin/broadcasts/" + id + "/end",
                                                        Map.of("note", "영상 확인 중 종료"))
                                                .status())
                                .isEqualTo(200);
        try {
            assertThat(Browser.visit(port).get(path).status()).isEqualTo(409);
        } finally {
            recordings.duringRead = null;
        }
        assertThat(admin.get(path + "?atMs=10000").status()).isEqualTo(409);
    }

    private java.sql.Timestamp deletedAt(long id) {
        return jdbc.sql("SELECT replay_deleted_at FROM broadcasts WHERE id=:id")
                .param("id", id)
                .query(java.sql.Timestamp.class)
                .single();
    }

    @Test
    @DisplayName("T-391-2 공개되지 않은 방송과 기한이 지난 방송에서는 삭제를 거절한다")
    void unavailable() {
        Browser admin = Browser.as(port, fixtures.member(Role.ADMIN));
        String path = "/api/broadcasts/" + broadcast.getId() + "/replay";
        assertThat(admin.put(visibility(broadcast.getId()), HIDE).status()).isEqualTo(409);
        assertThat(admin.delete(path).status()).isEqualTo(409);
        broadcast.end(EndReason.OPERATOR, Instant.now());
        broadcasts.save(broadcast);
        assertThat(admin.delete(path).status()).isEqualTo(409);
        assertThat(
                        Browser.visit(port)
                                .get(
                                        "/api/broadcasts/"
                                                + broadcast.getId()
                                                + "/scenes/full/playlist.m3u8")
                                .errorCode())
                .isEqualTo("INVALID_STATE");
        var scheduled =
                fixtures.scheduledBroadcast(knit.companyId(), broadcast.getHostId(), startedAt);
        String waiting = "/api/broadcasts/" + scheduled.getId() + "/replay";
        assertThat(admin.delete(waiting).status()).isEqualTo(409);
        scheduled.start(startedAt);
        scheduled.end(EndReason.HOST, Instant.now());
        broadcasts.save(scheduled);
        assertThat(admin.delete(waiting).status()).isEqualTo(409);
        var expired = fixtures.liveBroadcast(startedAt.minus(8, ChronoUnit.DAYS), knit);
        videos.add(
                expired.getId(),
                new Channel(
                        "old-" + expired.getId(),
                        "old-key-" + expired.getId(),
                        "in",
                        "https://live.test"));
        expired.end(EndReason.HOST, Instant.now().minus(7, ChronoUnit.DAYS));
        broadcasts.save(expired);
        assertThat(
                        Browser.visit(port)
                                .get(
                                        "/api/broadcasts/"
                                                + expired.getId()
                                                + "/scenes/full/playlist.m3u8")
                                .errorCode())
                .isEqualTo("INVALID_STATE");
        for (long invalidId : List.of(broadcast.getId(), scheduled.getId(), expired.getId())) {
            assertThat(admin.put(visibility(invalidId), HIDE).status()).isEqualTo(409);
            assertThat(admin.put(visibility(invalidId), PUBLISH).status()).isEqualTo(409);
            assertThat(
                            admin.get("/api/broadcasts/" + invalidId + "/scenes/full/playlist.m3u8")
                                    .status())
                    .isEqualTo(409);
        }
        assertThat(admin.put(visibility(0), HIDE).status()).isEqualTo(404);
        assertThat(admin.delete("/api/broadcasts/" + expired.getId() + "/replay").status())
                .isEqualTo(409);
    }

    @Test
    @DisplayName("T-401-79 꺼진 동안의 소개 시각이나 삭제한 목차로 장면과 재생 목록을 열 수 없다")
    void requiresRecordedMark() throws Exception {
        long id = broadcast.getId();
        String root = "/api/broadcasts/" + id + "/scenes/";
        String scene = root + knit.id() + "?atMs=10000";
        var guest = Browser.visit(port);
        var url = guest.get(scene).data().path("url").asText();
        assertThat(fetch(url).statusCode()).isEqualTo(200);
        jdbc.sql("DELETE FROM timeline_marks WHERE broadcast_id=:id AND offset_ms=10000")
                .param("id", id)
                .update();
        assertThat(guest.get(scene).errorCode()).isEqualTo("NOT_INTRODUCED");
        assertThat(fetch(url).statusCode()).isEqualTo(409);
        show(coat, 800);
        // 상품 탭은 방송 중에 실제 소개 이력으로 설명을 열 수 있다.
        assertThat(scene(coat).status()).isEqualTo(200);
        String off = root + coat.id() + "?atMs=800000";
        assertThat(guest.get(off).errorCode()).isEqualTo("NOT_INTRODUCED");
        broadcast.end(EndReason.HOST, Instant.now());
        broadcasts.save(broadcast);
        assertThat(guest.get(off).errorCode()).isEqualTo("NOT_INTRODUCED");
        assertThat(fetch(url).statusCode()).isEqualTo(409);
        assertThat(guest.get(root + knit.id() + "?atMs=600000").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("T-401-84 녹화 조회 도중 삭제하거나 교정한 목차로 장면과 재생 목록을 받지 못한다")
    void chapterChangesWhileLoading() throws Exception {
        long id = broadcast.getId();
        String root = "/api/broadcasts/" + id + "/scenes/" + knit.id();
        var guest = Browser.visit(port);
        var url = guest.get(root + "?atMs=10000").data().path("url").asText();
        recordings.duringRead =
                () ->
                        jdbc.sql(
                                        "DELETE FROM timeline_marks WHERE broadcast_id=:id AND offset_ms=10000")
                                .param("id", id)
                                .update();
        assertThat(fetch(url).statusCode()).isEqualTo(409);
        recordings.duringRead =
                () ->
                        jdbc.sql(
                                        "UPDATE timeline_marks SET product_id=:product WHERE broadcast_id=:id AND offset_ms=600000")
                                .param("product", coat.id())
                                .param("id", id)
                                .update();
        assertThat(guest.get(root + "?atMs=600000").errorCode()).isEqualTo("NOT_INTRODUCED");
    }

    @Test
    @DisplayName("T-401-84 녹화 조회 중 강제 종료되면 장면을 더 주지 않는다")
    void sceneClosedWhileLoading() throws Exception {
        var root = "/api/broadcasts/" + broadcast.getId() + "/scenes/" + knit.id();
        var url = Browser.visit(port).get(root + "?atMs=10000").data().path("url").asText();
        recordings.duringRead =
                () -> {
                    broadcast.end(EndReason.OPERATOR, Instant.now());
                    broadcasts.save(broadcast);
                };
        assertThat(fetch(url).statusCode()).isEqualTo(409);
    }

    @Test
    @DisplayName("T-401-84 녹화 조회 중 정상 종료하면 라이브 전용 장면은 닫고 만료된 주제도 숨긴다")
    void liveEndsWhileLoading() {
        long id = broadcast.getId();
        recordings.duringRead =
                () -> {
                    broadcast.end(EndReason.HOST, Instant.now());
                    broadcasts.save(broadcast);
                };
        assertThat(scene(knit).errorCode()).isEqualTo("INVALID_STATE");
        recordings.duringRead =
                () ->
                        jdbc.sql(
                                        "UPDATE timeline_marks SET expires_at=now() WHERE broadcast_id=:id AND offset_ms=600000")
                                .param("id", id)
                                .update();
        var timeline = Browser.visit(port).get("/api/broadcasts/" + id + "/timeline").data();
        assertThat(timeline.path("marks").size()).isEqualTo(2);
        assertThat(timeline.at("/replay/durationMs").asLong()).isPositive();
    }

    @Test
    @DisplayName("T-360-1 소개가 없는 방송에서 고른 시각만 전체 영상의 재생 위치로 바꾼다")
    void replayPoint() throws Exception {
        var unmarked = fixtures.liveBroadcast(startedAt, coat);
        long id = unmarked.getId();
        videos.add(id, new Channel("point-" + id, "point-key-" + id, "in", "https://live.test"));
        unmarked.end(EndReason.HOST, startedAt.plusSeconds(60));
        broadcasts.save(unmarked);
        videos.markClosed(id);
        String path = "/api/broadcasts/" + id + "/scenes/full";
        Browser guest = Browser.visit(port);
        recordings.startedAt = startedAt.minusSeconds(1);
        var point = guest.get(path + "?atMs=12501").data();
        assertThat(point.path("positionMs").asLong()).isEqualTo(11501);
        String url = point.path("url").asText();
        assertThat(url).isEqualTo(path + "/playlist.m3u8?atMs=12501&positionMs=11501");
        assertThat(fetch(url).body()).isEqualTo(fetch(path + "/playlist.m3u8").body());
        assertThat(guest.get(path + "?atMs=0").status()).isEqualTo(404);
        assertThat(guest.get(path + "?atMs=59000").status()).isEqualTo(404);
        for (String query :
                List.of("", "?atMs=-1", "?atMs=60000", "?atMs=abc", "?atMs=" + Long.MAX_VALUE)) {
            assertThat(guest.get(path + query).status()).as(query).isEqualTo(400);
        }
        assertThat(fetch(path + "/playlist.m3u8?atMs=12501").statusCode()).isEqualTo(400);
        assertThat(fetch(path + "/playlist.m3u8?positionMs=11501").statusCode()).isEqualTo(400);
        assertThat(fetch(url.replace("11501", "0")).statusCode()).isEqualTo(409);
        recordings.startedAt = startedAt;
        assertThat(guest.get(url).errorCode()).isEqualTo("SCENE_NOT_READY");
    }

    @Test
    @DisplayName("T-360-2 재생 위치를 받은 뒤에도 삭제를 확인하고 준비 중과 조회 실패를 나눈다")
    void replayPointAvailability() throws Exception {
        String path = "/api/broadcasts/" + broadcast.getId();
        String point = path + "/scenes/full?atMs=1155000";
        Browser guest = Browser.visit(port);
        assertThat(guest.get(point).errorCode()).isEqualTo("INVALID_STATE");
        broadcast.end(EndReason.TIME_LIMIT, Instant.now());
        broadcasts.save(broadcast);
        recordings.seconds = 1100;
        assertThat(guest.get(point).errorCode()).isEqualTo("SCENE_NOT_READY");
        recordings.broken = true;
        assertThat(guest.get(point).errorCode()).isEqualTo("VIDEO_UNAVAILABLE");
        recordings.broken = false;
        recordings.seconds = 1190;
        var ready = guest.get(point).data();
        assertThat(ready.path("positionMs").asLong()).isEqualTo(1155000);
        String playlist = ready.path("url").asText();
        assertThat(fetch(playlist).statusCode()).isEqualTo(200);
        assertThat(Browser.as(port, broadcast.getHostId()).delete(path + "/replay").status())
                .isEqualTo(200);
        assertThat(guest.get(point).errorCode()).isEqualTo("INVALID_STATE");
        assertThat(fetch(playlist).statusCode()).isEqualTo(409);
    }

    @Test
    @DisplayName("T-360-2 운영자 종료와 만료된 방송은 시각을 알아도 열리지 않는다")
    void replayPointUnavailable() {
        broadcast.end(EndReason.OPERATOR, Instant.now());
        broadcasts.save(broadcast);
        var expired = fixtures.liveBroadcast(startedAt.minus(8, ChronoUnit.DAYS), knit);
        videos.add(
                expired.getId(), new Channel("expired", "expired-key", "in", "https://live.test"));
        expired.end(EndReason.HOST, Instant.now().minus(7, ChronoUnit.DAYS));
        broadcasts.save(expired);
        Browser guest = Browser.visit(port);
        for (var ended : List.of(broadcast, expired)) {
            String path = "/api/broadcasts/" + ended.getId() + "/scenes/full";
            assertThat(guest.get(path + "?atMs=0").errorCode()).isEqualTo("INVALID_STATE");
            assertThat(guest.get(path + "/playlist.m3u8?atMs=0&positionMs=0").errorCode())
                    .isEqualTo("INVALID_STATE");
        }
    }

    @Test
    @DisplayName("T-360-2 녹화 조회 중에도 비공개로 바뀌면 운영자만 시각과 재생 목록을 받는다")
    void replayPointVisibility() {
        long id = broadcast.getId();
        broadcast.end(EndReason.HOST, Instant.now());
        broadcasts.save(broadcast);
        Browser guest = Browser.visit(port);
        Browser host = Browser.as(port, broadcast.getHostId());
        Browser admin = Browser.as(port, fixtures.member(Role.ADMIN));
        String path = "/api/broadcasts/" + id;
        String point = path + "/scenes/full?atMs=10000";
        String url = guest.get(point).data().path("url").asText();
        assertThat(guest.get(url).status()).isEqualTo(200);
        recordings.duringRead =
                () -> assertThat(admin.put(visibility(id), HIDE).status()).isEqualTo(200);
        try {
            for (String endpoint : List.of(point, url)) {
                assertThat(admin.put(visibility(id), PUBLISH).status()).isEqualTo(200);
                assertThat(guest.get(endpoint).errorCode()).isEqualTo("INVALID_STATE");
            }
        } finally {
            recordings.duringRead = null;
        }
        for (String endpoint : List.of(point, url)) {
            assertThat(host.get(endpoint).status()).isEqualTo(409);
            assertThat(admin.get(endpoint).status()).isEqualTo(200);
        }
        assertThat(host.delete(path + "/replay").status()).isEqualTo(200);
        assertThat(admin.get(point).status()).isEqualTo(409);
        assertThat(admin.get(url).status()).isEqualTo(409);
    }

    private void show(Product product, int seconds) {
        events.productChanged(broadcast, product.id(), startedAt.plusSeconds(seconds));
    }

    private Answer scene(Product product) {
        return Browser.visit(port)
                .get("/api/broadcasts/" + broadcast.getId() + "/scenes/" + product.id());
    }

    private HttpResponse<String> fetch(String path) throws Exception {
        URI uri = URI.create("http://localhost:" + port + path);
        return HttpClient.newHttpClient()
                .send(HttpRequest.newBuilder(uri).build(), BodyHandlers.ofString());
    }
}
