package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import com.tcomuse.support.LiveSocket;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** AWS 대신 가짜 통로를 쓴다. 진짜 IVS로 영상이 나오는지는 T-27에서 손으로 본다. */
@IntegrationTest
@Import(BroadcastVideoTest.FakeConfig.class)
class BroadcastVideoTest {

    private static final Instant TOMORROW = Instant.parse("2026-12-27T11:00:00Z");

    static class FakeChannels implements VideoChannels {

        private final AtomicInteger count = new AtomicInteger();
        private final Set<String> open = ConcurrentHashMap.newKeySet();
        private volatile boolean broken;
        private volatile boolean stopping;

        /** 채널이 만들어지고 답이 오기 전에 일어나는 일. */
        private volatile Runnable whileCreating = () -> {};

        @Override
        public Channel create(long broadcastId) {
            check();
            String name = broadcastId + "-" + count.incrementAndGet();
            open.add("arn:" + name);
            whileCreating.run();
            return new Channel("arn:" + name, "key-arn:" + name, "in-" + name, "https://" + name);
        }

        @Override
        public String readStreamKey(String streamKeyArn) {
            check();
            return streamKeyArn.replace("key-arn:", "secret-");
        }

        @Override
        public boolean close(String arn, String streamKeyArn) {
            check();
            if (stopping) {
                return false;
            }
            open.remove(arn);
            return true;
        }

        private void check() {
            if (broken) {
                throw new IllegalStateException("AWS가 답하지 않음");
            }
        }

        long openFor(long broadcastId) {
            return open.stream().filter(arn -> arn.startsWith("arn:" + broadcastId + "-")).count();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FakeConfig {

        @Bean
        FakeChannels fakeChannels() {
            return new FakeChannels();
        }
    }

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private FakeChannels channels;
    @Autowired private BroadcastVideoService videos;
    @Autowired private BroadcastTimeLimit timeLimit;
    @Autowired private JdbcClient jdbc;

    private long companyId;
    private long hostId;
    private Browser host;
    private long id;

    @BeforeEach
    void scheduled() {
        channels.broken = false;
        channels.stopping = false;
        channels.whileCreating = () -> {};
        companyId = fixtures.member(Role.COMPANY);
        hostId = fixtures.member(Role.SHOWHOST);
        host = Browser.as(port, hostId);
        id = scheduledBroadcast();
    }

    @Test
    @DisplayName("T-23 켜면 기다리던 시청자가 영상 주소를 받고, 나중에 들어와도 받는다")
    void viewersGetVideo() {
        BlockingQueue<JsonNode> waiting = Browser.visit(port).connect().listenBroadcast(id);
        Answer ingest = ingest(host, id);
        assertThat(ingest.status()).isEqualTo(200);
        assertThat(ingest.data().path("endpoint").asText()).startsWith("in-" + id);
        assertThat(playbackUrl(id)).as("켜기 전").isEmpty();

        start(id);

        JsonNode news = LiveSocket.next(waiting);
        assertThat(news.path("type").asText()).isEqualTo("BROADCAST_STARTED");
        assertThat(news.at("/data/playbackUrl").asText()).startsWith("https://" + id);
        assertThat(playbackUrl(id)).isEqualTo(news.at("/data/playbackUrl").asText());

        end(id);
        assertThat(playbackUrl(id)).as("끝난 뒤").isEmpty();
    }

    @Test
    @DisplayName("T-322-31 영상 통로를 만드는 사이에 AI 방송을 취소하면 만든 통로를 지운다")
    void closesChannelOfCancelled() {
        Browser company = Browser.as(port, companyId);
        long product = fixtures.product(companyId, 9_900, 1).id();
        Instant tomorrow = Instant.now().plus(Duration.ofHours(25));
        long ai =
                company.post(
                                UUID.randomUUID(),
                                "/api/ai-broadcasts",
                                Map.of(
                                        "title", "겨울 옷",
                                        "productIds", List.of(product),
                                        "startsAt", tomorrow.toString()))
                        .data()
                        .path("id")
                        .asLong();
        channels.whileCreating =
                () ->
                        assertThat(company.delete("/api/ai-broadcasts/" + ai).status())
                                .isEqualTo(200);

        assertThat(ingest(company, ai).status()).isEqualTo(404);
        assertThat(channels.openFor(ai)).isZero();
    }

    @Test
    @DisplayName("T-23 영상 없이 켜 둔 방송에 영상을 붙이면 보던 사람이 주소를 받는다")
    void addsVideoWhileLive() {
        start(id);
        BlockingQueue<JsonNode> viewer = Browser.visit(port).connect().listenBroadcast(id);

        ingest(host, id);

        assertThat(LiveSocket.next(viewer).at("/data/playbackUrl").asText())
                .isEqualTo(playbackUrl(id));
    }

    @Test
    @DisplayName("T-24 한 쇼호스트가 방송 두 개를 함께 켜도 영상 통로와 열쇠가 다르다")
    void keepsApart() {
        long other = scheduledBroadcast();
        Answer first = ingest(host, id);
        Answer second = ingest(host, other);
        start(id);
        start(other);

        assertThat(first.data().path("streamKey")).isNotEqualTo(second.data().path("streamKey"));
        assertThat(playbackUrl(id)).startsWith("https://" + id + "-");
        assertThat(playbackUrl(other)).startsWith("https://" + other + "-");

        end(id);
        videos.closeEnded();
        assertThat(channels.openFor(id)).isZero();
        assertThat(channels.openFor(other)).isEqualTo(1);
        assertThat(playbackUrl(other)).isNotEmpty();
    }

    @Test
    @DisplayName("T-24 여러 번 한꺼번에 불러도, 새로고침해도 통로는 하나다")
    void opensOnce() {
        List<CompletableFuture<Answer>> calls =
                IntStream.range(0, 8)
                        .mapToObj(i -> CompletableFuture.supplyAsync(() -> ingest(host, id)))
                        .toList();
        List<Answer> answers = calls.stream().map(CompletableFuture::join).toList();

        assertThat(answers).extracting(Answer::status).containsOnly(200);
        assertThat(answers).extracting(Answer::data).containsOnly(ingest(host, id).data());
        assertThat(channels.openFor(id)).isEqualTo(1);
    }

    @Test
    @DisplayName("T-25 송출 키는 진행하는 사람만 받고, 시청자의 답과 DB에는 없다")
    void onlyHostGetsKey() {
        assertThat(ingest(Browser.visit(port), id).status()).isEqualTo(401);
        assertThat(ingest(Browser.as(port, companyId), id).status()).isEqualTo(404);
        assertThat(ingest(member(Role.BUYER), id).status()).isEqualTo(403);
        assertThat(ingest(member(Role.SHOWHOST), id).status()).isEqualTo(404);
        assertThat(channels.openFor(id)).isZero();

        String key = ingest(host, id).data().path("streamKey").asText();
        start(id);

        assertThat(key).startsWith("secret-");
        assertThat(Browser.visit(port).get("/api/broadcasts/" + id).body().toString())
                .doesNotContain("secret-", "arn:");
        assertThat(
                        jdbc.sql("SELECT v::text FROM broadcast_videos v WHERE broadcast_id = :id")
                                .param("id", id)
                                .query(String.class)
                                .single())
                .doesNotContain(key);
    }

    @Test
    @DisplayName("T-26 AWS가 답하지 않으면 까닭을 알리고, 살아나면 다시 된다")
    void videoServiceDown() {
        channels.broken = true;
        Answer failed = ingest(host, id);
        assertThat(failed.status()).isEqualTo(503);
        assertThat(failed.errorCode()).isEqualTo("VIDEO_UNAVAILABLE");

        channels.broken = false;
        assertThat(ingest(host, id).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("T-26 끝난 방송의 통로는 지워질 때까지 다시 지우고, 다시 만들지 않는다")
    void closesUntilGone() {
        ingest(host, id);
        videos.closeEnded();
        start(id);
        videos.closeEnded();
        assertThat(channels.openFor(id)).as("켜기 전과 방송 중").isEqualTo(1);

        end(id);
        channels.broken = true;
        videos.closeEnded();
        channels.broken = false;
        channels.stopping = true;
        videos.closeEnded();
        assertThat(channels.openFor(id)).isEqualTo(1);

        channels.stopping = false;
        videos.closeEnded();
        assertThat(channels.openFor(id)).isZero();
        assertThat(ingest(host, id).status()).isEqualTo(409);
        assertThat(channels.openFor(id)).isZero();
    }

    @Test
    @DisplayName("T-40 켠 지 2시간이 지나면 저절로 끝나고, 보던 사람에게 까닭을 알리고, 영상 통로를 지운다")
    void endsAtTimeLimit() {
        ingest(host, id);
        start(id);
        BlockingQueue<JsonNode> viewer = Browser.visit(port).connect().listenBroadcast(id);
        startedAgo(id, Duration.ofHours(2));

        timeLimit.endOverdue();
        videos.closeEnded();
        timeLimit.endOverdue();

        JsonNode news = LiveSocket.next(viewer);
        assertThat(news.path("type").asText()).isEqualTo("BROADCAST_ENDED");
        assertThat(news.at("/data/endReason").asText()).isEqualTo("TIME_LIMIT");
        assertThat(viewer).isEmpty();
        JsonNode seen = seen(id);
        assertThat(seen.path("status").asText()).isEqualTo("ENDED");
        assertThat(seen.path("endReason").asText()).isEqualTo("TIME_LIMIT");
        assertThat(seen.path("endsAt").isNull()).isTrue();
        assertThat(channels.openFor(id)).isZero();
        assertThat(
                        jdbc.sql(
                                        """
                                        SELECT count(*) FROM broadcast_events
                                        WHERE broadcast_id = :id AND type = 'ENDED'
                                        """)
                                .param("id", id)
                                .query(Long.class)
                                .single())
                .isEqualTo(1);
    }

    @Test
    @DisplayName("T-40 2시간이 안 된 방송, 시작 전인 방송, 쇼호스트가 끝낸 방송은 건드리지 않는다")
    void keepsOthers() {
        long scheduled = scheduledBroadcast();
        long endedByHost = scheduledBroadcast();
        start(endedByHost);
        startedAgo(endedByHost, Duration.ofHours(3));
        end(endedByHost);
        ingest(host, id);
        start(id);
        startedAgo(id, Duration.ofMinutes(119));

        timeLimit.endOverdue();
        videos.closeEnded();

        assertThat(seen(id).path("status").asText()).isEqualTo("LIVE");
        assertThat(channels.openFor(id)).isEqualTo(1);
        assertThat(seen(scheduled).path("status").asText()).isEqualTo("SCHEDULED");
        assertThat(seen(endedByHost).path("endReason").asText()).isEqualTo("HOST");
    }

    @Test
    @DisplayName("T-40 방송 중에는 저절로 끝날 때를 알려 준다")
    void tellsWhenItEnds() {
        assertThat(seen(id).path("endsAt").isNull()).as("켜기 전").isTrue();

        start(id);

        JsonNode seen = seen(id);
        assertThat(Instant.parse(seen.path("endsAt").asText()))
                .isEqualTo(Instant.parse(seen.path("startedAt").asText()).plusSeconds(7200));
    }

    private void startedAgo(long broadcastId, Duration ago) {
        jdbc.sql("UPDATE broadcasts SET started_at = :at WHERE id = :id")
                .param("at", Timestamp.from(Instant.now().minus(ago)))
                .param("id", broadcastId)
                .update();
    }

    private JsonNode seen(long broadcastId) {
        return Browser.visit(port).get("/api/broadcasts/" + broadcastId).data();
    }

    private long scheduledBroadcast() {
        return fixtures.scheduledBroadcast(companyId, hostId, TOMORROW).getId();
    }

    private Browser member(Role role) {
        return Browser.as(port, fixtures.member(role));
    }

    private static Answer ingest(Browser who, long broadcastId) {
        return who.post("/api/broadcasts/" + broadcastId + "/ingest");
    }

    private void start(long broadcastId) {
        assertThat(host.post("/api/broadcasts/" + broadcastId + "/start").status()).isEqualTo(200);
    }

    private void end(long broadcastId) {
        assertThat(host.post("/api/broadcasts/" + broadcastId + "/end").status()).isEqualTo(200);
    }

    private String playbackUrl(long broadcastId) {
        return Browser.visit(port)
                .get("/api/broadcasts/" + broadcastId)
                .data()
                .path("playbackUrl")
                .asText("");
    }
}
