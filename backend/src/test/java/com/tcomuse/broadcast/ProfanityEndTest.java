package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.speech.FakeProfanity;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import com.tcomuse.support.LiveSocket;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;

/** AI 엔진 대신 시험이 글자를 보낸다. 욕설은 지어낸 말이고, 영상은 {@link BroadcastVideoTest}의 가짜 통로다. */
@IntegrationTest
@TestPropertySource(properties = "app.speech.enabled=true")
@Import({BroadcastVideoTest.FakeConfig.class, FakeProfanity.class})
@ExtendWith(OutputCaptureExtension.class)
class ProfanityEndTest {

    private static final String WORD = "뿡빵";
    private static final String SAID = "아 뿡빵이네 진짜";

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private BroadcastVideoTest.FakeChannels channels;
    @Autowired private BroadcastVideoService videos;

    private long companyId;
    private long hostId;
    private long operatorId;
    private Browser host;
    private Browser operator;
    private Browser anyone;

    @BeforeEach
    void members() {
        companyId = fixtures.member(Role.COMPANY);
        hostId = fixtures.member(Role.SHOWHOST);
        operatorId = fixtures.member(Role.ADMIN);
        host = Browser.as(port, hostId);
        operator = Browser.as(port, operatorId);
        anyone = Browser.visit(port);
    }

    @ParameterizedTest
    @ValueSource(strings = {SAID, "뿡빵.", "아 뿡 빵", "야뿡빵", "앗뿡빵 뿡빵", "뿡빵역 앞에서 뿡빵"})
    @DisplayName("T-170 목록의 말을 하면 방송이 끝나고, 보던 사람에게 한 번 알리고, 영상도 끊긴다")
    void ends(String said) throws Exception {
        long id = live();
        String ticket = ticket(id);
        BlockingQueue<JsonNode> viewer = anyone.connect().listenBroadcast(id);
        Instant spokenAt = Instant.now().minusSeconds(3).truncatedTo(ChronoUnit.MILLIS);

        assertThat(say(ticket, UUID.randomUUID(), spokenAt, said).status()).isEqualTo(200);

        assertThat(status(id)).isEqualTo("ENDED");
        assertThat(events(id)).containsExactly("STARTED", "ENDED");
        assertThat(incidents(id)).containsExactly(WORD + " " + spokenAt);
        JsonNode news = LiveSocket.next(viewer);
        assertThat(news.path("type").asText()).isEqualTo("BROADCAST_ENDED");
        assertThat(news.at("/data/endReason").asText()).isEqualTo("PROFANITY");
        assertThat(news.path("data").properties())
                .as("시청자에게 가는 소식에는 때와 종류만 있다")
                .extracting(Map.Entry::getKey)
                .containsExactlyInAnyOrder("endedAt", "endReason");
        assertThat(viewer.poll(300, TimeUnit.MILLISECONDS)).isNull();

        videos.closeEnded();
        assertThat(channels.openFor(id)).isZero();
        assertThat(say(ticket, SAID).status()).as("끝난 뒤에 온 말").isEqualTo(409);
        assertThat(incidents(id)).hasSize(1);
    }

    @Test
    @DisplayName("T-170 목록에 없는 말로는 끝나지 않는다")
    void otherWordsDoNotEnd() {
        long id = live();
        String ticket = ticket(id);
        for (String said :
                List.of("안녕하세요 반갑습니다", "뿡빵역 앞 매장이에요", "앗뿡빵", "진짜 뿡 빵", "뿡 빵", "뿡 하고 빵 나와요", "뿌직")) {
            assertThat(say(ticket, said).status()).isEqualTo(200);
        }
        assertStillLive(id);
    }

    @Test
    @DisplayName("T-171 두 줄에 나뉘어 온 욕설로도 끝난다")
    void endsAcrossLines() {
        long id = live();
        String ticket = ticket(id);
        assertThat(say(ticket, "이거 뭐야. 아 뿡").status()).isEqualTo(200);
        assertThat(status(id)).isEqualTo("LIVE");

        assertThat(say(ticket, "빵 다음 상품이에요").status()).isEqualTo(200);

        assertThat(status(id)).isEqualTo("ENDED");
        assertThat(incidents(id)).hasSize(1).first().asString().startsWith(WORD);
    }

    @Test
    @DisplayName("T-171 바로 앞줄이 아니거나 연결이 바뀌었으면 잇지 않는다")
    void joinsOnlyPreviousLine() {
        long id = live();
        String ticket = ticket(id);
        say(ticket, "이거 뭐야. 아 뿡");
        say(ticket, "다음 상품이에요");
        say(ticket, "빵 드세요");
        assertStillLive(id);

        say(ticket, "이거 뭐야. 아 뿡");
        String next = ticket(id);
        say(next, "빵 드세요");
        assertStillLive(id);
    }

    @Test
    @DisplayName("T-171 다시 온 같은 줄은 자기 뒤에 잇지 않는다")
    void doesNotJoinResentLine() {
        long id = live();
        String ticket = ticket(id);
        UUID line = UUID.randomUUID();
        // 같은 줄이 새 줄로 두 번 오면 "아 뿡 빵"이 되어 끝난다.
        for (int i = 0; i < 2; i++) {
            assertThat(say(ticket, line, Instant.now(), "빵 좋아하세요 아 뿡").status()).isEqualTo(200);
        }
        assertStillLive(id);

        say(ticket, "빵 좋아하세요 아 뿡");
        assertThat(status(id)).isEqualTo("ENDED");
    }

    @Test
    @DisplayName("T-172 끝내다 실패하면 아무것도 남지 않고, 다시 온 같은 줄로 끝난다")
    void triesAgain(CapturedOutput output) throws Exception {
        long id = live();
        String ticket = ticket(id);
        BlockingQueue<JsonNode> viewer = anyone.connect().listenBroadcast(id);
        assertThat(say(ticket, "이거 뭐야. 아 뿡").status()).isEqualTo(200);
        // 방송마다 한 줄이라 먼저 있던 줄과 부딪힌다.
        jdbc.sql("INSERT INTO broadcast_incidents VALUES (:id, :operator, '먼저 있던 줄', now())")
                .param("id", id)
                .param("operator", operatorId)
                .update();
        UUID line = UUID.randomUUID();

        for (int i = 0; i < 2; i++) {
            assertThat(say(ticket, line, Instant.now(), "빵 뿌직뿌뿌").status()).isEqualTo(500);
            assertThat(status(id)).isEqualTo("LIVE");
            assertThat(events(id)).containsExactly("STARTED");
        }
        assertThat(viewer.poll(300, TimeUnit.MILLISECONDS)).isNull();

        jdbc.sql("DELETE FROM broadcast_incidents WHERE broadcast_id = :id")
                .param("id", id)
                .update();
        assertThat(say(ticket, line, Instant.now(), "빵 뿌직뿌뿌").status()).isEqualTo(200);
        assertThat(status(id)).isEqualTo("ENDED");
        assertThat(LiveSocket.next(viewer).at("/data/endReason").asText()).isEqualTo("PROFANITY");
        assertThat(output)
                .contains("욕설이 나와 방송을 끝냄: broadcastId=" + id)
                .doesNotContain("뿌직", "이거 뭐야", WORD, ticket);
    }

    @Test
    @DisplayName("T-173 욕설 여러 줄과 진행자, 운영자가 한꺼번에 끝내도 한 번만 끝나고 이긴 쪽의 기록만 남는다")
    void endsOnce() throws Exception {
        for (int round = 0; round < 5; round++) {
            long id = live();
            String ticket = ticket(id);
            BlockingQueue<JsonNode> viewer = anyone.connect().listenBroadcast(id);

            List<CompletableFuture<Integer>> ends =
                    IntStream.range(0, 8)
                            .mapToObj(i ->
                                    CompletableFuture.supplyAsync(() ->
                                            switch (i) {
                                                case 6 -> endAsHost(id).status();
                                                case 7 -> endAsOperator(id).status();
                                                default -> say(ticket, SAID).status();
                                            }))
                            .toList();
            List<Integer> statuses = ends.stream().map(CompletableFuture::join).toList();

            assertThat(statuses).containsAnyOf(200).isSubsetOf(200, 409);
            assertThat(events(id)).containsExactly("STARTED", "ENDED");
            String reason = LiveSocket.next(viewer).at("/data/endReason").asText();
            assertThat(viewer.poll(300, TimeUnit.MILLISECONDS)).isNull();
            assertThat(find(host.get("/api/broadcasts/mine"), id).path("endReason").asText())
                    .isEqualTo(reason);
            assertThat(incidents(id)).hasSize("PROFANITY".equals(reason) ? 1 : 0);
        }
    }

    @Test
    @DisplayName("T-173 사람이 먼저 끝냈으면 그 결과가 그대로 남는다")
    void firstOneWins() {
        long byHost = live();
        String hostTicket = ticket(byHost);
        endAsHost(byHost);
        assertThat(say(hostTicket, SAID).status()).isEqualTo(409);
        assertThat(incidents(byHost)).isEmpty();

        long bySpeech = live();
        say(ticket(bySpeech), SAID);
        assertThat(endAsHost(bySpeech).data().path("endReason").asText()).isEqualTo("PROFANITY");
        assertThat(endAsOperator(bySpeech).data().path("endedNow").asBoolean()).isFalse();
        assertThat(incidents(bySpeech)).hasSize(1);
    }

    @Test
    @DisplayName("T-174 걸린 말과 때는 운영자만 본다. 진행자와 기업은 욕설로 끝난 것만 안다")
    void onlyOperatorsSeeWord() {
        long id = live();
        Instant spokenAt = Instant.now().minusSeconds(3).truncatedTo(ChronoUnit.MILLIS);
        say(ticket(id), UUID.randomUUID(), spokenAt, SAID);
        long byOperator = live();
        endAsOperator(byOperator);

        Answer ended = operator.get("/api/admin/broadcasts/ended");
        JsonNode seen = find(ended, id);
        assertThat(seen.path("endReason").asText()).isEqualTo("PROFANITY");
        assertThat(seen.path("matchedWord").asText()).isEqualTo(WORD);
        assertThat(Instant.parse(seen.path("spokenAt").asText())).isEqualTo(spokenAt);
        assertThat(seen.path("endNote").isNull()).isTrue();
        assertThat(find(ended, byOperator).path("matchedWord").isNull()).isTrue();
        assertThat(find(ended, byOperator).path("spokenAt").isNull()).isTrue();

        for (Browser theirs : List.of(host, Browser.as(port, companyId))) {
            Answer mine = theirs.get("/api/broadcasts/mine");
            assertThat(find(mine, id).path("endReason").asText()).isEqualTo("PROFANITY");
            assertThat(find(mine, id).path("endNote").isNull()).isTrue();
            assertThat(find(mine, byOperator).path("endNote").asText()).isEqualTo("이유");
            Answer report = theirs.get("/api/broadcasts/" + id + "/report");
            assertThat(report.data().path("endReason").asText()).isEqualTo("PROFANITY");
            assertHidden(mine, report);
        }
        assertHidden(anyone.get("/api/broadcasts"), anyone.get("/api/broadcasts/" + id));
        assertHidden(anyone.get("/api/broadcasts/" + id + "/chats"));
        assertThat(host.get("/api/admin/broadcasts/ended").status()).isEqualTo(403);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "NULL, NULL, NULL, NULL",
                ":operator, '이유', '말', now()",
                ":operator, NULL, '말', now()",
                ":operator, '이유', '말', NULL",
                ":operator, NULL, NULL, NULL",
                "NULL, '이유', NULL, NULL",
                "NULL, NULL, '말', NULL",
                "NULL, NULL, '', now()"
            })
    @DisplayName("T-175 운영자가 끝낸 줄과 욕설로 끝난 줄이 섞인 모양은 DB가 막는다")
    void databaseRefusesMixedRows(String values) {
        long id = live();
        assertThatThrownBy(() ->
                        jdbc.sql(
                                        """
                                        INSERT INTO broadcast_incidents (broadcast_id, created_at,
                                            operator_id, note, matched_word, spoken_at)
                                        VALUES (:id, now(), %s)
                                        """
                                                .formatted(values))
                                .param("id", id)
                                .param("operator", operatorId)
                                .update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private static void assertHidden(Answer... answers) {
        for (Answer answer : answers) {
            assertThat(answer.status()).isEqualTo(200);
            assertThat(answer.body().toString()).doesNotContain(WORD, "matchedWord", "spokenAt");
        }
    }

    /** 영상까지 이어 켠 방송. */
    private long live() {
        long id = fixtures.scheduledBroadcast(companyId, hostId, Instant.now()).getId();
        assertThat(host.post("/api/broadcasts/" + id + "/ingest").status()).isEqualTo(200);
        assertThat(host.post("/api/broadcasts/" + id + "/start").status()).isEqualTo(200);
        return id;
    }

    private String ticket(long id) {
        Answer answer = host.post("/api/broadcasts/" + id + "/speech-ticket");
        assertThat(answer.status()).isEqualTo(200);
        return answer.data().path("ticket").asText();
    }

    private Answer say(String ticket, String text) {
        return say(ticket, UUID.randomUUID(), Instant.now(), text);
    }

    private Answer say(String ticket, UUID lineId, Instant spokenAt, String text) {
        return anyone.post(
                "/internal/speech/lines",
                Map.of(
                        "ticket",
                        ticket,
                        "lineId",
                        lineId.toString(),
                        "spokenAt",
                        spokenAt.toString(),
                        "text",
                        text));
    }

    private Answer endAsHost(long id) {
        return host.post("/api/broadcasts/" + id + "/end");
    }

    private Answer endAsOperator(long id) {
        return operator.post("/api/admin/broadcasts/" + id + "/end", Map.of("note", "이유"));
    }

    private void assertStillLive(long id) {
        assertThat(status(id)).isEqualTo("LIVE");
        assertThat(events(id)).containsExactly("STARTED");
        assertThat(incidents(id)).isEmpty();
    }

    private String status(long id) {
        return anyone.get("/api/broadcasts/" + id).data().path("status").asText();
    }

    private List<String> events(long id) {
        return jdbc.sql("SELECT type FROM broadcast_events WHERE broadcast_id = :id ORDER BY id")
                .param("id", id)
                .query(String.class)
                .list();
    }

    /** 욕설로 끝난 줄의 걸린 말과 말한 때. */
    private List<String> incidents(long id) {
        return jdbc.sql(
                        """
                        SELECT matched_word, spoken_at FROM broadcast_incidents
                        WHERE broadcast_id = :id AND matched_word IS NOT NULL
                        """)
                .param("id", id)
                .query((row, number) -> row.getString(1) + " " + row.getTimestamp(2).toInstant())
                .list();
    }

    private static JsonNode find(Answer answer, long id) {
        assertThat(answer.status()).isEqualTo(200);
        return StreamSupport.stream(answer.data().spliterator(), false)
                .filter(each -> each.path("id").asLong() == id)
                .findFirst()
                .orElseThrow();
    }
}
