package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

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

/** S3 대신 가짜 녹화를 쓴다. 진짜 녹화가 나오는지는 T-59에서 손으로 본다. */
@IntegrationTest
@Import(SceneTest.FakeConfig.class)
class SceneTest {

    private static final int PIECE_SECONDS = 2;

    static class FakeRecordings implements Recordings {

        private volatile Instant startedAt;
        private volatile int seconds;
        private volatile boolean broken;

        @Override
        public List<Recording> findAll(String channelArn) {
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
        recordings.startedAt = startedAt;
        recordings.seconds = 1190;
        recordings.broken = false;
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
