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
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class BroadcastHostTest {

    private static final Instant TOMORROW = Instant.parse("2026-12-27T11:00:00Z");

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private BroadcastTimeLimit timeLimit;

    private long companyId;
    private long hostId;
    private Browser host;
    private long id;

    @BeforeEach
    void scheduled() {
        companyId = fixtures.member(Role.COMPANY);
        hostId = fixtures.member(Role.SHOWHOST);
        host = Browser.as(port, hostId);
        id = fixtures.scheduledBroadcast(companyId, hostId, TOMORROW).getId();
    }

    @Test
    @DisplayName("T-19 진행하는 쇼호스트가 켜면 방송 중이 되고 첫 화면 목록에 나온다")
    void starts() {
        assertThat(liveIds()).doesNotContain(id);

        Answer answer = start(host);

        assertThat(answer.status()).isEqualTo(200);
        assertThat(answer.data().path("status").asText()).isEqualTo("LIVE");
        assertThat(liveIds()).contains(id);
        JsonNode seen = Browser.visit(port).get("/api/broadcasts/" + id).data();
        assertThat(seen.path("status").asText()).isEqualTo("LIVE");
        assertThat(seen.path("startedAt")).isEqualTo(answer.data().path("startedAt"));
        assertThat(events()).containsExactly("STARTED");
        Answer ingest = host.post("/api/broadcasts/" + id + "/ingest");
        assertThat(ingest.status()).as("영상을 끈 서버에서도 켜진다").isEqualTo(200);
        assertThat(ingest.data().isNull()).isTrue();
    }

    @Test
    @DisplayName("T-19 켜기를 여러 번 한꺼번에 눌러도 한 번만 켜진다")
    void startsOnce() {
        List<Answer> answers = together(() -> start(host));

        assertThat(answers).extracting(Answer::status).containsOnly(200);
        assertThat(answers.stream().map(a -> a.data().path("startedAt")).distinct()).hasSize(1);
        assertThat(events()).containsExactly("STARTED");
    }

    @Test
    @DisplayName("T-20 끝내면 목록에서 바로 빠지고 보던 사람에게 알린다")
    void ends() {
        start(host);
        BlockingQueue<JsonNode> viewer = Browser.visit(port).connect().listenBroadcast(id);

        Answer answer = end(host);

        assertThat(answer.status()).isEqualTo(200);
        assertThat(answer.data().path("status").asText()).isEqualTo("ENDED");
        assertThat(answer.data().path("endReason").asText()).isEqualTo("HOST");
        assertThat(liveIds()).doesNotContain(id);
        JsonNode news = LiveSocket.next(viewer);
        assertThat(news.path("type").asText()).isEqualTo("BROADCAST_ENDED");
        assertThat(news.path("broadcastId").asLong()).isEqualTo(id);
        assertThat(news.at("/data/endedAt")).isEqualTo(answer.data().path("endedAt"));
        assertThat(news.at("/data/endReason").asText()).isEqualTo("HOST");
        assertThat(events()).containsExactly("STARTED", "ENDED");
    }

    @Test
    @DisplayName("T-20 끝내기를 여러 번 한꺼번에 눌러도 한 번만 끝나고 소식도 한 번만 간다")
    void endsOnce() throws Exception {
        start(host);
        BlockingQueue<JsonNode> viewer = Browser.visit(port).connect().listenBroadcast(id);

        List<Answer> answers = together(() -> end(host));

        assertThat(answers).extracting(Answer::status).containsOnly(200);
        assertThat(answers.stream().map(a -> a.data().path("endedAt")).distinct()).hasSize(1);
        assertThat(events()).containsExactly("STARTED", "ENDED");
        LiveSocket.next(viewer);
        assertThat(viewer.poll(500, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    @DisplayName("T-20 끝난 방송은 다시 켜지지 않고, 켠 적 없는 방송은 끝낼 수 없다")
    void keepsOrder() {
        Answer tooEarly = end(host);
        assertThat(tooEarly.status()).isEqualTo(409);
        assertThat(tooEarly.errorCode()).isEqualTo("INVALID_STATE");

        start(host);
        end(host);
        Answer again = start(host);

        assertThat(again.status()).isEqualTo(409);
        assertThat(again.errorCode()).isEqualTo("INVALID_STATE");
        assertThat(liveIds()).doesNotContain(id);
    }

    @Test
    @DisplayName("T-21 맡지 않은 사람은 켜고 끌 수 없다")
    void onlyItsHost() {
        Browser otherHost = member(Role.SHOWHOST);
        Browser company = Browser.as(port, companyId);

        assertThat(start(Browser.visit(port)).status()).isEqualTo(401);
        assertThat(start(member(Role.BUYER)).status()).isEqualTo(403);
        assertThat(start(company).status()).as("쇼호스트에게 맡긴 기업").isEqualTo(404);
        assertThat(start(otherHost).status()).isEqualTo(404);
        assertThat(events()).isEmpty();

        start(host);
        assertThat(end(Browser.visit(port)).status()).isEqualTo(401);
        assertThat(end(member(Role.BUYER)).status()).isEqualTo(403);
        assertThat(end(company).status()).as("쇼호스트에게 맡긴 기업").isEqualTo(404);
        assertThat(end(otherHost).status()).isEqualTo(404);
        assertThat(liveIds()).contains(id);
    }

    @Test
    @DisplayName("T-19 T-21 기업이 직접 진행하는 방송은 그 기업만 켜고 끈다")
    void companyStartsItsOwn() {
        Browser company = Browser.as(port, companyId);
        id = fixtures.scheduledBroadcast(companyId, companyId, TOMORROW).getId();

        for (Browser other : List.of(member(Role.COMPANY), host)) {
            assertThat(start(other).status()).isEqualTo(404);
            assertThat(other.post("/api/broadcasts/" + id + "/ingest").status()).isEqualTo(404);
        }
        assertThat(events()).isEmpty();

        assertThat(company.post("/api/broadcasts/" + id + "/ingest").status()).isEqualTo(200);
        assertThat(start(company).status()).isEqualTo(200);
        assertThat(liveIds()).contains(id);
        assertThat(end(member(Role.COMPANY)).status()).isEqualTo(404);
        assertThat(end(host).status()).isEqualTo(404);
        assertThat(end(company).status()).isEqualTo(200);
        assertThat(events()).containsExactly("STARTED", "ENDED");
    }

    @Test
    @DisplayName("T-21 내 방송 목록에는 쇼호스트는 맡은 방송, 기업은 맡긴 방송만 나온다")
    void seesOnlyMine() {
        long anotherHost = fixtures.member(Role.SHOWHOST);
        long other = fixtures.scheduledBroadcast(companyId, anotherHost, TOMORROW).getId();

        assertThat(mine(host)).containsExactly(id);
        assertThat(mine(Browser.as(port, companyId))).containsExactly(other, id);
        assertThat(mine(member(Role.COMPANY))).isEmpty();
        assertThat(Browser.visit(port).get("/api/broadcasts/mine").status()).isEqualTo(401);
        assertThat(member(Role.BUYER).get("/api/broadcasts/mine").status()).isEqualTo(403);
    }

    @Test
    @DisplayName("T-21 내 방송은 켜져 있는 것, 최근에 만든 시작 전, 최근에 켰다 끝난 것 순서로 나온다")
    void mineInOrder() {
        long later = waiting();
        long live = waiting();
        long endedFirst = waiting();
        long endedLast = waiting();
        for (long each : List.of(endedFirst, endedLast)) {
            host.post("/api/broadcasts/" + each + "/start");
            host.post("/api/broadcasts/" + each + "/end");
        }
        host.post("/api/broadcasts/" + live + "/start");

        assertThat(mine(host)).containsExactly(live, later, id, endedLast, endedFirst);
    }

    @Test
    @DisplayName("T-21 같은 순간에 만들거나 켠 방송은 나중에 만든 것이 앞에 나온다")
    void mineInOrderAtTheSameMoment() {
        long next = waiting();
        long last = waiting();
        sameMoment("created_at");
        assertThat(mine(host)).containsExactly(last, next, id);

        for (long each : List.of(id, next, last)) {
            host.post("/api/broadcasts/" + each + "/start");
        }
        sameMoment("started_at");
        assertThat(mine(host)).containsExactly(last, next, id);
    }

    @Test
    @DisplayName("T-40 영상을 보내지 않는 서버에서는 오래 켜 둬도 끝나지 않는다")
    void noLimitWithoutVideo() {
        long old = fixtures.liveBroadcast(Instant.now().minus(Duration.ofHours(3))).getId();

        timeLimit.endOverdue();

        JsonNode seen = Browser.visit(port).get("/api/broadcasts/" + old).data();
        assertThat(seen.path("status").asText()).isEqualTo("LIVE");
        assertThat(seen.path("endsAt").isNull()).isTrue();
    }

    private void sameMoment(String column) {
        jdbc.sql("UPDATE broadcasts SET " + column + " = :at WHERE host_id = :host")
                .param("at", Timestamp.from(TOMORROW))
                .param("host", hostId)
                .update();
    }

    private long waiting() {
        return fixtures.scheduledBroadcast(companyId, hostId, TOMORROW).getId();
    }

    private Browser member(Role role) {
        return Browser.as(port, fixtures.member(role));
    }

    private Answer start(Browser who) {
        return who.post("/api/broadcasts/" + id + "/start");
    }

    private Answer end(Browser who) {
        return who.post("/api/broadcasts/" + id + "/end");
    }

    private static List<Answer> together(Supplier<Answer> press) {
        List<CompletableFuture<Answer>> presses =
                IntStream.range(0, 8).mapToObj(i -> CompletableFuture.supplyAsync(press)).toList();
        return presses.stream().map(CompletableFuture::join).toList();
    }

    private List<Long> liveIds() {
        return ids(Browser.visit(port).get("/api/broadcasts"));
    }

    private static List<Long> mine(Browser who) {
        return ids(who.get("/api/broadcasts/mine"));
    }

    private static List<Long> ids(Answer answer) {
        assertThat(answer.status()).isEqualTo(200);
        return StreamSupport.stream(answer.data().spliterator(), false)
                .map(each -> each.path("id").asLong())
                .toList();
    }

    private List<String> events() {
        return jdbc.sql("SELECT type FROM broadcast_events WHERE broadcast_id = :id ORDER BY id")
                .param("id", id)
                .query(String.class)
                .list();
    }
}
