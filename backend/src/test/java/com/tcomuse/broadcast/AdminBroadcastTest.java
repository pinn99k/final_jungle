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
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** 영상을 끊는 것까지 보려고 {@link BroadcastVideoTest}의 가짜 통로를 쓴다. */
@IntegrationTest
@Import(BroadcastVideoTest.FakeConfig.class)
class AdminBroadcastTest {

    private static final String ENDED = "/api/admin/broadcasts/ended";
    private static final String PAGED = ENDED + "?paged=true";
    private static final String NOTE = "위험한 말을 되풀이함";

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private BroadcastVideoTest.FakeChannels channels;
    @Autowired private BroadcastVideoService videos;

    private Instant now;
    private long companyId;
    private long hostId;
    private long operatorId;
    private Browser operator;

    @BeforeEach
    void members() {
        now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        companyId = fixtures.member(Role.COMPANY);
        hostId = fixtures.member(Role.SHOWHOST);
        operatorId = fixtures.member(Role.ADMIN);
        operator = Browser.as(port, operatorId);
    }

    @Test
    @DisplayName("T-80 운영자가 이유를 적어 끝내면 목록에서 빠지고, 보던 사람에게 한 번 알리고, 영상도 끊긴다")
    void ends() throws Exception {
        long id = live();
        BlockingQueue<JsonNode> viewer = Browser.visit(port).connect().listenBroadcast(id);

        Answer answer = end(operator, id, "  " + NOTE + "\n");

        assertThat(answer.status()).isEqualTo(200);
        assertThat(answer.data().path("status").asText()).isEqualTo("ENDED");
        assertThat(answer.data().path("endReason").asText()).isEqualTo("OPERATOR");
        assertThat(answer.data().path("endedNow").asBoolean()).isTrue();
        assertThat(Browser.visit(port).get("/api/broadcasts").data().findValuesAsText("id"))
                .doesNotContain(Long.toString(id));
        assertThat(events(id)).containsExactly("STARTED", "ENDED");
        assertThat(notes(id)).containsExactly(operatorId + ":" + NOTE);

        JsonNode news = LiveSocket.next(viewer);
        assertThat(news.path("type").asText()).isEqualTo("BROADCAST_ENDED");
        assertThat(news.path("data").properties())
                .as("시청자에게 가는 소식에는 때와 종류만 있다")
                .extracting(Map.Entry::getKey)
                .containsExactlyInAnyOrder("endedAt", "endReason");
        assertThat(news.at("/data/endedAt")).isEqualTo(answer.data().path("endedAt"));
        assertThat(news.at("/data/endReason").asText()).isEqualTo("OPERATOR");
        assertThat(viewer.poll(500, TimeUnit.MILLISECONDS)).isNull();

        videos.closeEnded();
        assertThat(channels.openFor(id)).isZero();
        assertThat(
                        Browser.visit(port)
                                .get("/api/broadcasts/" + id)
                                .data()
                                .path("playbackUrl")
                                .isNull())
                .isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  \n\t ", "201"})
    @DisplayName("T-80 이유가 비었거나 200자를 넘으면 끝나지 않는다")
    void needsNote(String note) {
        long id = live();

        Answer answer = end(operator, id, "201".equals(note) ? "가".repeat(201) : note);

        assertThat(answer.status()).isEqualTo(400);
        assertThat(answer.errorCode()).isEqualTo("VALIDATION_ERROR");
        assertStillLive(id);
    }

    @Test
    @DisplayName("T-80 200자는 앞뒤 빈칸을 지우고 센다")
    void countsWithoutBlanks() {
        long id = live();

        assertThat(end(operator, id, " " + "가".repeat(200) + " ").status()).isEqualTo(200);

        assertThat(notes(id)).containsExactly(operatorId + ":" + "가".repeat(200));
    }

    @Test
    @DisplayName("T-80 없는 방송은 404, 켠 적 없는 방송은 409이고 그대로다")
    void onlyLive() {
        long scheduled = fixtures.scheduledBroadcast(companyId, hostId, now).getId();

        assertThat(end(operator, Long.MAX_VALUE, NOTE).status()).isEqualTo(404);
        Answer tooEarly = end(operator, scheduled, NOTE);

        assertThat(tooEarly.status()).isEqualTo(409);
        assertThat(tooEarly.errorCode()).isEqualTo("INVALID_STATE");
        assertThat(status(scheduled)).isEqualTo("SCHEDULED");
        assertThat(notes(scheduled)).isEmpty();
    }

    @Test
    @DisplayName("T-80 이유를 저장하지 못하면 방송도 끝나지 않고 소식도 가지 않는다")
    void allOrNothing() throws Exception {
        long id = live();
        BlockingQueue<JsonNode> viewer = Browser.visit(port).connect().listenBroadcast(id);
        // 방송마다 한 줄이라 먼저 있던 줄과 부딪힌다.
        note(id);

        assertThat(end(operator, id, NOTE).status()).isEqualTo(500);

        assertThat(status(id)).isEqualTo("LIVE");
        assertThat(events(id)).containsExactly("STARTED");
        assertThat(viewer.poll(500, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    @DisplayName("T-81 먼저 끝낸 쪽의 결과가 남고, 늦은 운영자는 이유가 저장되지 않은 것을 안다")
    void firstOneWins() {
        long byHost = live();
        assertThat(endAsHost(byHost).status()).isEqualTo(200);
        Answer late = end(operator, byHost, NOTE);
        assertThat(late.status()).isEqualTo(200);
        assertThat(late.data().path("endedNow").asBoolean()).isFalse();
        assertThat(late.data().path("endReason").asText()).isEqualTo("HOST");
        assertThat(notes(byHost)).isEmpty();

        long byOperator = live();
        end(operator, byOperator, NOTE);
        assertThat(endAsHost(byOperator).data().path("endReason").asText()).isEqualTo("OPERATOR");
        Answer second = end(Browser.as(port, fixtures.member(Role.ADMIN)), byOperator, "다른 이유");
        assertThat(second.data().path("endedNow").asBoolean()).isFalse();
        assertThat(notes(byOperator)).containsExactly(operatorId + ":" + NOTE);
    }

    @Test
    @DisplayName("T-81 쇼호스트와 운영자들이 한꺼번에 끝내도 한 번만 끝나고, 이긴 쪽의 이유만 남는다")
    void endsOnce() throws Exception {
        for (int round = 0; round < 5; round++) {
            long id = live();
            BlockingQueue<JsonNode> viewer = Browser.visit(port).connect().listenBroadcast(id);

            List<CompletableFuture<Answer>> presses =
                    IntStream.range(0, 8)
                            .mapToObj(i ->
                                    CompletableFuture.supplyAsync(() ->
                                            i == 0 ? endAsHost(id) : end(operator, id, "이유 " + i)))
                            .toList();
            List<Answer> answers = presses.stream().map(CompletableFuture::join).toList();

            assertThat(answers).extracting(Answer::status).containsOnly(200);
            assertThat(answers.stream().map(each -> each.data().path("endedAt")).distinct())
                    .hasSize(1);
            assertThat(events(id)).containsExactly("STARTED", "ENDED");
            List<String> winners =
                    IntStream.range(1, 8)
                            .filter(i -> answers.get(i).data().path("endedNow").asBoolean())
                            .mapToObj(i -> operatorId + ":이유 " + i)
                            .toList();
            boolean hostWon = "HOST".equals(answers.get(0).data().path("endReason").asText());
            assertThat(winners).hasSize(hostWon ? 0 : 1);
            assertThat(notes(id)).isEqualTo(winners);
            LiveSocket.next(viewer);
            assertThat(viewer.poll(300, TimeUnit.MILLISECONDS)).isNull();
        }
    }

    @Test
    @DisplayName("T-82 운영자가 아니면 방송을 끝내거나 끝난 방송 목록을 볼 수 없다")
    void onlyOperators() {
        long id = live();
        assertThat(Browser.visit(port).get(ENDED).status()).isEqualTo(401);
        assertThat(Browser.visit(port).get(PAGED).status()).isEqualTo(401);
        assertThat(end(Browser.visit(port), id, NOTE).status()).isEqualTo(401);
        for (Role role : List.of(Role.BUYER, Role.SHOWHOST, Role.COMPANY)) {
            Browser other = Browser.as(port, fixtures.member(role));
            assertThat(other.get(ENDED).status()).as(role.name()).isEqualTo(403);
            assertThat(other.get(PAGED).status()).as(role.name()).isEqualTo(403);
            assertThat(end(other, id, NOTE).status()).as(role.name()).isEqualTo(403);
        }
        assertThat(end(Browser.as(port, hostId), id, NOTE).status()).isEqualTo(403);
        assertThat(end(Browser.as(port, companyId), id, NOTE).status()).isEqualTo(403);
        assertStillLive(id);
    }

    @Test
    @DisplayName("T-83 끝난 이유는 진행한 쇼호스트와 맡긴 기업의 내 방송에만 나온다")
    void onlyTheirNote() {
        long stopped = live();
        String endedAt = end(operator, stopped, NOTE).data().path("endedAt").asText();
        long finished = ended(now, "HOST");
        Answer reviewed =
                Browser.as(port, companyId)
                        .post("/api/broadcasts/" + stopped + "/review", Map.of("stars", 4));
        assertThat(reviewed.status()).isEqualTo(201);

        for (long member : List.of(hostId, companyId)) {
            Answer mine = Browser.as(port, member).get("/api/broadcasts/mine");
            JsonNode seen = find(mine, stopped);
            assertThat(seen.path("endNote").asText()).isEqualTo(NOTE);
            assertThat(seen.path("stars").asInt()).as("평가와 함께 나온다").isEqualTo(4);
            assertThat(seen.path("endReason").asText()).isEqualTo("OPERATOR");
            assertThat(seen.path("endedAt").asText()).isEqualTo(endedAt);
            assertThat(find(mine, finished).path("endNote").isNull()).isTrue();
        }
        long otherHost = fixtures.member(Role.SHOWHOST);
        fixtures.scheduledBroadcast(companyId, otherHost, now);
        for (long other : List.of(otherHost, fixtures.member(Role.COMPANY))) {
            assertThat(Browser.as(port, other).get("/api/broadcasts/mine").body().toString())
                    .doesNotContain(NOTE);
        }
        for (String path : List.of("/api/broadcasts", "/api/broadcasts/" + stopped)) {
            assertThat(Browser.visit(port).get(path).body().toString())
                    .doesNotContain(NOTE, "endNote", "operator");
        }
    }

    @Test
    @DisplayName("T-83 기업이 직접 켠 방송을 끝내면 그 기업만 이유를 본다")
    void companyRunsItself() {
        long id = live(companyId);

        assertThat(end(operator, id, NOTE).data().path("endedNow").asBoolean()).isTrue();

        JsonNode seen = find(Browser.as(port, companyId).get("/api/broadcasts/mine"), id);
        assertThat(seen.path("hostId").asLong()).isEqualTo(companyId);
        assertThat(seen.path("endNote").asText()).isEqualTo(NOTE);
        assertThat(Browser.as(port, hostId).get("/api/broadcasts/mine").body().toString())
                .doesNotContain(NOTE);
    }

    @Test
    @DisplayName("T-84 운영자는 최근에 끝난 방송 20개와 어떻게 끝났는지를 본다")
    void seesRecentlyEnded() {
        List<Long> ids =
                LongStream.range(0, 21).mapToObj(i -> ended(now.plusMillis(i), "HOST")).toList();
        long last = ended(now.plusMillis(21), "OPERATOR");
        note(last);

        Answer answer = operator.get(ENDED);

        assertThat(answer.status()).isEqualTo(200);
        JsonNode rows = answer.data();
        assertThat(rows).hasSize(20);
        JsonNode first = rows.path(0);
        assertThat(first.path("id").asLong()).isEqualTo(last);
        assertThat(first.path("title").asText()).isEqualTo("시험 방송");
        assertThat(Instant.parse(first.path("endedAt").asText())).isEqualTo(now.plusMillis(21));
        assertThat(first.path("endReason").asText()).isEqualTo("OPERATOR");
        assertThat(first.path("endNote").asText()).isEqualTo(NOTE);
        assertThat(rows.path(1).path("id").asLong()).isEqualTo(ids.get(20));
        assertThat(rows.path(1).path("endReason").asText()).isEqualTo("HOST");
        assertThat(rows.path(1).path("endNote").isNull()).isTrue();
        assertThat(rows.path(19).path("id").asLong()).isEqualTo(ids.get(2));
        assertThat(operator.get(PAGED).data().path("nextBefore").asLong()).isEqualTo(ids.get(2));
    }

    @Test
    @DisplayName("T-420-3 끝난 방송은 종료 시각이 같아도 중복 없이 20개씩 찾고 이전 방송의 경고도 읽는다")
    void endedPages() {
        long first = ended(now, "TIME_LIMIT");
        jdbc.sql(
                        """
                        INSERT INTO speech_warnings (broadcast_id, kind, word, spoken_at)
                        VALUES (:id, 'PROFANITY', '시험', :at)
                        """)
                .param("id", first)
                .param("at", Timestamp.from(now))
                .update();
        long second = ended(now, "HOST");
        for (int i = 0; i < 19; i++) ended(now, "HOST");
        var query = PAGED + "&q=batch420-" + companyId;
        jdbc.sql("UPDATE broadcasts SET title=:title WHERE company_id=:company")
                .param("title", "Batch420-" + companyId)
                .param("company", companyId)
                .update();
        var page = operator.get(query).data();
        assertThat(page.path("broadcasts")).hasSize(20);
        assertThat(page.path("nextBefore").asLong()).isEqualTo(second);
        // T-469-1 종료 시각이 같아도 마지막 페이지와 그 방송의 경고만 읽는다.
        assertThat(page.has("pagination")).isFalse();
        var numbered = operator.get(query + "&page=2").data();
        assertThat(numbered.at("/pagination/totalCount").asInt()).isEqualTo(21);
        assertThat(numbered.at("/pagination/pageSize").asInt()).isEqualTo(20);
        assertThat(numbered.at("/pagination/page").asInt()).isEqualTo(2);
        assertThat(numbered.path("broadcasts")).hasSize(1);
        assertThat(numbered.at("/broadcasts/0/id").asLong()).isEqualTo(first);
        assertThat(numbered.at("/warnings/0/broadcastId").asLong()).isEqualTo(first);
        var hosts = operator.get(query + "&reason=HOST&page=2").data();
        assertThat(hosts.at("/pagination/totalCount").asInt()).isEqualTo(20);
        assertThat(hosts.at("/pagination/page").asInt()).isEqualTo(1);
        assertThat(hosts.path("broadcasts")).hasSize(20);
        assertThat(operator.get(query + "&page=0").status()).isEqualTo(400);
        assertThat(operator.get(query + "&page=1&before=" + second).status()).isEqualTo(400);
        long newer = ended(now.plusSeconds(1), "HOST");
        jdbc.sql("UPDATE broadcasts SET title=:title WHERE id=:id")
                .param("title", "Batch420-" + companyId)
                .param("id", newer)
                .update();
        var last = operator.get(query + "&before=" + second).data();
        assertThat(last.path("broadcasts")).hasSize(1);
        assertThat(last.at("/broadcasts/0/id").asLong()).isEqualTo(first);
        assertThat(last.at("/warnings/0/broadcastId").asLong()).isEqualTo(first);
        assertThat(last.path("nextBefore").isNull()).isTrue();
        assertThat(
                        operator.get(PAGED + "&reason=TIME_LIMIT&q=%23" + first)
                                .data()
                                .path("broadcasts"))
                .hasSize(1);
        assertThat(operator.get(query + "&oldest=true").data().at("/broadcasts/0/id").asLong())
                .isEqualTo(first);
        assertThat(
                        operator.get(query + "&oldest=true&before=" + first)
                                .data()
                                .at("/broadcasts/0/id")
                                .asLong())
                .isEqualTo(second);
        assertThat(operator.get(query + "&visibility=PRIVATE").data().path("broadcasts")).isEmpty();
        assertThat(operator.get(PAGED + "&q=" + "a".repeat(200)).status()).isEqualTo(200);
        assertThat(operator.get(PAGED + "&q=" + "a".repeat(201)).status()).isEqualTo(400);
        assertThat(operator.get(PAGED + "&visibility=OTHER").status()).isEqualTo(400);
        assertThat(operator.get(PAGED + "&before=-1").status()).isEqualTo(400);
    }

    private long live() {
        return live(hostId);
    }

    /** 영상까지 이어 켠 방송. */
    private long live(long startedBy) {
        long id = fixtures.scheduledBroadcast(companyId, startedBy, now).getId();
        Browser host = Browser.as(port, startedBy);
        assertThat(host.post("/api/broadcasts/" + id + "/ingest").status()).isEqualTo(200);
        assertThat(host.post("/api/broadcasts/" + id + "/start").status()).isEqualTo(200);
        assertThat(channels.openFor(id)).isEqualTo(1);
        return id;
    }

    private static Answer end(Browser who, long id, String note) {
        return who.post(
                "/api/admin/broadcasts/" + id + "/end", Collections.singletonMap("note", note));
    }

    private Answer endAsHost(long id) {
        return Browser.as(port, hostId).post("/api/broadcasts/" + id + "/end");
    }

    private void assertStillLive(long id) {
        assertThat(status(id)).isEqualTo("LIVE");
        assertThat(events(id)).containsExactly("STARTED");
        assertThat(notes(id)).isEmpty();
    }

    private String status(long id) {
        return Browser.visit(port).get("/api/broadcasts/" + id).data().path("status").asText();
    }

    private List<String> events(long id) {
        return jdbc.sql("SELECT type FROM broadcast_events WHERE broadcast_id = :id ORDER BY id")
                .param("id", id)
                .query(String.class)
                .list();
    }

    /** 끝낸 운영자와 적은 이유. */
    private List<String> notes(long id) {
        return jdbc.sql(
                        """
                        SELECT operator_id || ':' || note FROM broadcast_incidents
                        WHERE broadcast_id = :id
                        """)
                .param("id", id)
                .query(String.class)
                .list();
    }

    private long ended(Instant at, String reason) {
        long id = fixtures.scheduledBroadcast(companyId, hostId, at).getId();
        jdbc.sql(
                        """
                        UPDATE broadcasts
                        SET status = 'ENDED', started_at = :at, ended_at = :at, end_reason = :reason
                        WHERE id = :id
                        """)
                .param("at", Timestamp.from(at))
                .param("reason", reason)
                .param("id", id)
                .update();
        return id;
    }

    private void note(long broadcastId) {
        jdbc.sql("INSERT INTO broadcast_incidents VALUES (:broadcast, :operator, :note, now())")
                .param("broadcast", broadcastId)
                .param("operator", operatorId)
                .param("note", NOTE)
                .update();
    }

    private static JsonNode find(Answer answer, long id) {
        assertThat(answer.status()).isEqualTo(200);
        return StreamSupport.stream(answer.data().spliterator(), false)
                .filter(each -> each.path("id").asLong() == id)
                .findFirst()
                .orElseThrow();
    }
}
