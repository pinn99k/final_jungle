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
class SpeechWarningTest {

    private static final String WORD = "뿡빵";
    private static final String SAID = "아 뿡빵이네 진짜";
    private static final String SORRY = "죄송합니다. 제가 말실수했어요.";

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;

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
    @ValueSource(strings = {SAID, "뿡빵.", "야뿡빵", "앗뿡빵 뿡빵", "뿡빵역 앞에서 뿡빵"})
    @DisplayName("T-170 목록의 말을 하면 소리만 꺼지고, 까닭은 쇼호스트에게만 간다")
    void soundGoesOff(String said) throws Exception {
        long id = live();
        String ticket = ticket(id);
        BlockingQueue<JsonNode> viewer = anyone.connect().listenBroadcast(id);
        BlockingQueue<JsonNode> mine = host.connect().listenNotices();
        Instant spokenAt = Instant.now().minusSeconds(3).truncatedTo(ChronoUnit.MILLIS);

        assertThat(say(ticket, UUID.randomUUID(), spokenAt, said).status()).isEqualTo(200);

        assertThat(anyone.get("/api/broadcasts/" + id).data().path("status").asText())
                .isEqualTo("LIVE");
        assertThat(events(id)).containsExactly("STARTED");
        assertThat(rows(id)).containsExactly("PROFANITY " + WORD + " " + spokenAt + " null");

        JsonNode news = LiveSocket.next(viewer);
        assertThat(news.path("type").asText()).isEqualTo("SOUND_CHANGED");
        assertThat(news.at("/data/off").asBoolean()).isTrue();
        assertThat(news.at("/data/note").isNull()).isTrue();
        assertThat(news.path("data").properties())
                .as("시청자에게 가는 소식")
                .extracting(Map.Entry::getKey)
                .containsExactlyInAnyOrder("off", "version", "note");
        assertThat(viewer.poll(300, TimeUnit.MILLISECONDS)).isNull();
        assertThat(sound(id).path("off").asBoolean()).isTrue();

        JsonNode warned = LiveSocket.next(mine);
        assertThat(warned.path("type").asText()).isEqualTo("SPEECH_WARNINGS_CHANGED");
        JsonNode warning = warned.at("/data/open/0");
        assertThat(warning.path("word").asText()).isEqualTo(WORD);
        assertThat(warning.path("reason").asText()).isNotBlank();
        assertThat(warning.path("advice").asText()).isNotBlank();
        assertThat(warnings(id).path("open")).isEqualTo(warned.at("/data/open"));
    }

    @Test
    @DisplayName("T-170 목록에 없는 말로는 꺼지지 않는다")
    void otherWordsKeepSound() {
        long id = live();
        String ticket = ticket(id);
        for (String said :
                List.of("안녕하세요 반갑습니다", "뿡빵역 앞 매장이에요", "앗뿡빵", "진짜 뿡 빵", "뿡 하고 빵 나와요", "뿌직", SORRY)) {
            assertThat(say(ticket, said).status()).isEqualTo(200);
        }
        assertThat(sound(id).path("off").asBoolean()).isFalse();
        assertThat(rows(id)).isEmpty();
    }

    @Test
    @DisplayName("T-171 한 글자씩 띄어 적힌 말로는 한 줄이든 두 줄이든 꺼지지 않는다")
    void spelledOutWordKeepsSound() {
        long id = live();
        String ticket = ticket(id);
        for (String said : List.of("이거 뭐야. 아 뿡 빵", "아 뿡", "빵 다음 상품이에요", "아", "뿡 빵")) {
            assertThat(say(ticket, said).status()).isEqualTo(200);
        }
        assertThat(rows(id)).isEmpty();
    }

    @Test
    @DisplayName("T-172 저장하다 실패하면 아무것도 남지 않고, 다시 온 같은 줄로 꺼진다. 처리한 줄이 또 오면 다시 걸리지 않는다")
    void triesAgain(CapturedOutput output) throws Exception {
        long id = live();
        String ticket = ticket(id);
        BlockingQueue<JsonNode> viewer = anyone.connect().listenBroadcast(id);
        assertThat(say(ticket, "이거 뭐야. 아 뿡").status()).isEqualTo(200);
        UUID line = UUID.randomUUID();
        jdbc.sql(
                        "ALTER TABLE speech_warnings ADD CONSTRAINT broken CHECK (broadcast_id <> "
                                + id
                                + ")")
                .update();
        try {
            assertThat(say(ticket, line, Instant.now(), "빵 뿌직뿌뿌").status()).isEqualTo(500);
        } finally {
            jdbc.sql("ALTER TABLE speech_warnings DROP CONSTRAINT broken").update();
        }
        assertThat(rows(id)).isEmpty();
        assertThat(viewer.poll(300, TimeUnit.MILLISECONDS)).isNull();

        assertThat(say(ticket, line, Instant.now(), "빵 뿌직뿌뿌").status()).isEqualTo(200);
        assertThat(LiveSocket.next(viewer).at("/data/off").asBoolean()).isTrue();
        release(id, false);
        assertThat(say(ticket, line, Instant.now(), "빵 뿌직뿌뿌").status()).isEqualTo(200);
        assertThat(rows(id)).hasSize(1);
        assertThat(sound(id).path("off").asBoolean()).isFalse();
        // DB가 막은 까닭은 드라이버가 적는다. 거기에도 앞뒤에 한 말은 없다.
        assertThat(output).doesNotContain("뿌직뿌뿌", "이거 뭐야", ticket);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {SORRY, "죄송합니다", "아 정말 죄송해요 여러분", "사과드립니다.", "제가 말 실수했습니다", "방금 말은 미안합니다"})
    @DisplayName("T-173 사과하면 모두 풀리고, 시청자에게는 정해 둔 한 줄만 간다")
    void apologyTurnsSoundOn(String sorry) throws Exception {
        long id = live();
        String ticket = ticket(id);
        BlockingQueue<JsonNode> viewer = anyone.connect().listenBroadcast(id);
        BlockingQueue<JsonNode> mine = host.connect().listenNotices();
        say(ticket, SAID);
        say(ticket, SAID);
        say(ticket, "뿌직뿌");
        assertThat(rows(id)).as("같은 말은 하나로 센다").hasSize(2);
        JsonNode off = LiveSocket.next(viewer);
        LiveSocket.next(mine);
        assertThat(LiveSocket.next(mine).at("/data/open")).hasSize(2);

        assertThat(say(ticket, sorry).status()).isEqualTo(200);

        JsonNode on = LiveSocket.next(viewer);
        assertThat(on.at("/data/off").asBoolean()).isFalse();
        assertThat(on.at("/data/note").asText()).isEqualTo("방금 한 말을 사과했어요");
        assertThat(on.at("/data/version").asLong()).isGreaterThan(off.at("/data/version").asLong());
        assertThat(sound(id).path("version")).isEqualTo(on.at("/data/version"));
        assertThat(sound(id).path("off").asBoolean()).isFalse();
        JsonNode told = LiveSocket.next(mine);
        assertThat(told.at("/data/open")).isEmpty();
        assertThat(told.at("/data/released").asText()).isEqualTo("CORRECTED");
        assertThat(rows(id)).allMatch(row -> row.endsWith(" CORRECTED"));

        say(ticket, SAID);
        assertThat(sound(id).path("off").asBoolean()).as("푼 뒤에 또 했다").isTrue();
        assertThat(rows(id)).hasSize(3);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "다음 상품이에요",
                "죄송하지만 품절이에요",
                "죄송합니다만 품절이에요",
                "죄송합니다라고 할 줄 알았죠",
                "사과 드실 분",
                "사과 드려요, 뿡빵",
                "죄송합니다 뿡빵아",
                "뿌직뿌 죄송합니다"
            })
    @DisplayName("T-173 사과가 아니거나, 사과하다 또 위험한 말을 하면 풀리지 않는다")
    void othersKeepSoundOff(String said) {
        long id = live();
        String ticket = ticket(id);
        say(ticket, SAID);
        assertThat(say(ticket, said).status()).isEqualTo(200);
        assertThat(sound(id).path("off").asBoolean()).isTrue();
        assertThat(warnings(id).at("/open/0/word").asText()).isEqualTo(WORD);
    }

    @Test
    @DisplayName("T-173 한 줄에서 바로 사과한 말은 걸지 않고, 사과한 뒤에 한 말은 건다")
    void correctedInTheSameLine() {
        long id = live();
        String ticket = ticket(id);
        say(ticket, "아 뿡빵이네. 죄송합니다 말실수했어요");
        assertThat(rows(id)).isEmpty();
        say(ticket, "죄송합니다 근데 뿡빵이네");
        assertThat(rows(id)).hasSize(1);
    }

    @Test
    @DisplayName("T-174 걸린 말과 까닭, 푼 방법은 시청자가 받는 답에 없다. 그 방송의 진행자와 운영자만 본다")
    void onlyHostAndOperatorsSeeWord() {
        long id = live();
        String ticket = ticket(id);
        say(ticket, SAID);
        for (boolean open : List.of(true, false)) {
            if (!open) {
                say(ticket, SORRY);
            }
            assertHidden(anyone.get("/api/broadcasts"), anyone.get("/api/broadcasts/" + id));
            assertHidden(anyone.get("/api/broadcasts/" + id + "/chats"));
            assertHidden(host.get("/api/broadcasts/mine"));
            assertHidden(Browser.as(port, companyId).get("/api/broadcasts/mine"));
        }
        String path = "/api/broadcasts/" + id + "/speech-warnings";
        assertThat(anyone.get(path).status()).isEqualTo(401);
        assertThat(Browser.as(port, fixtures.member(Role.BUYER)).get(path).status()).isEqualTo(403);
        for (long other :
                List.of(companyId, fixtures.member(Role.COMPANY), fixtures.member(Role.SHOWHOST))) {
            assertThat(Browser.as(port, other).get(path).status()).isEqualTo(404);
        }
        assertThat(host.get(path).status()).isEqualTo(200);

        String records = "/api/admin/broadcasts/speech-warnings";
        assertThat(anyone.get(records).status()).isEqualTo(401);
        assertThat(host.get(records).status()).isEqualTo(403);
        JsonNode seen = record(id);
        assertThat(seen.path("word").asText()).isEqualTo(WORD);
        assertThat(seen.path("kind").asText()).isEqualTo("PROFANITY");
        assertThat(seen.path("releasedBy").asText()).isEqualTo("CORRECTED");
        assertThat(seen.path("releasedAt").isNull()).isFalse();
        host.post("/api/broadcasts/" + id + "/end");
        assertThat(record(id)).as("끝난 뒤에도 본다").isEqualTo(seen);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "'PROFANITY', '', now(), NULL, NULL",
                "'OTHER', '말', now(), NULL, NULL",
                "'PROFANITY', '말', now(), now(), NULL",
                "'PROFANITY', '말', now(), NULL, 'HOST'",
                "'PROFANITY', '말', now(), now(), 'OTHER'",
                "'PROFANITY', '말', NULL, NULL, NULL"
            })
    @DisplayName("T-175 모양이 틀린 줄은 DB가 막는다")
    void databaseRefusesWrongRows(String values) {
        long id = live();
        assertThatThrownBy(() ->
                        jdbc.sql(
                                        """
                                        INSERT INTO speech_warnings
                                            (broadcast_id, kind, word, spoken_at, released_at, released_by)
                                        VALUES (:id, %s)
                                        """
                                                .formatted(values))
                                .param("id", id)
                                .update())
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() ->
                        jdbc.sql(
                                        """
                                        UPDATE broadcasts SET status = 'ENDED', ended_at = now(),
                                            end_reason = 'PROFANITY' WHERE id = :id
                                        """)
                                .param("id", id)
                                .update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("T-178 쇼호스트가 직접 풀거나 말을 들을 수 없어 화면이 풀면 켜지고, 푼 방법은 시청자에게 가지 않는다")
    void hostTurnsSoundOn(boolean lost) throws Exception {
        long id = live();
        String ticket = ticket(id);
        BlockingQueue<JsonNode> viewer = anyone.connect().listenBroadcast(id);
        BlockingQueue<JsonNode> mine = host.connect().listenNotices();
        say(ticket, SAID);
        LiveSocket.next(viewer);
        LiveSocket.next(mine);

        assertThat(release(id, lost).data().path("open")).isEmpty();

        JsonNode on = LiveSocket.next(viewer);
        assertThat(on.at("/data/off").asBoolean()).isFalse();
        assertThat(on.at("/data/note").isNull()).isTrue();
        String by = lost ? "LOST" : "HOST";
        assertThat(LiveSocket.next(mine).at("/data/released").asText()).isEqualTo(by);
        assertThat(record(id).path("releasedBy").asText()).isEqualTo(by);
    }

    @Test
    @DisplayName("T-178 화면에 보이던 경고만 풀리고, 두 번 눌러도 같고, 남의 방송은 풀 수 없다")
    void releasesOnlyShown() throws Exception {
        long id = live();
        String ticket = ticket(id);
        BlockingQueue<JsonNode> viewer = anyone.connect().listenBroadcast(id);
        say(ticket, SAID);
        List<Long> shown = openIds(id);
        say(ticket, "뿌직뿌");

        String path = "/api/broadcasts/" + id + "/speech-warnings/release";
        Map<String, Object> request = Map.of("ids", shown, "lost", false);
        assertThat(anyone.post(path, request).status()).isEqualTo(401);
        assertThat(Browser.as(port, fixtures.member(Role.BUYER)).post(path, request).status())
                .isEqualTo(403);
        for (long other :
                List.of(companyId, fixtures.member(Role.COMPANY), fixtures.member(Role.SHOWHOST))) {
            assertThat(Browser.as(port, other).post(path, request).status()).isEqualTo(404);
        }
        assertThat(host.post(path, Map.of("ids", List.of())).status()).isEqualTo(400);
        long another = live();
        assertThat(
                        host.post(
                                        "/api/broadcasts/" + another + "/speech-warnings/release",
                                        request)
                                .status())
                .isEqualTo(200);
        assertThat(openIds(id)).as("다른 방송의 번호로는 풀리지 않는다").hasSize(2);

        for (int i = 0; i < 2; i++) {
            assertThat(host.post(path, request).status()).isEqualTo(200);
            assertThat(warnings(id).at("/open/0/word").asText()).isEqualTo("뿌직뿌");
            assertThat(sound(id).path("off").asBoolean()).isTrue();
        }

        assertThat(host.post(path, Map.of("ids", openIds(id), "lost", false)).status())
                .isEqualTo(200);
        assertThat(LiveSocket.next(viewer).at("/data/off").asBoolean()).isTrue();
        JsonNode on = LiveSocket.next(viewer);
        assertThat(on.at("/data/off").asBoolean()).isFalse();
        assertThat(on.at("/data/version").asLong())
                .as("하나만 풀렸을 때는 켜졌다고 알리지 않는다")
                .isEqualTo(sound(id).path("version").asLong());
    }

    @Test
    @DisplayName("T-179 꺼진 채 방송이 끝나면 기록이 닫히고, 끝난 뒤에는 걸거나 풀 수 없다")
    void endClosesWarnings() throws Exception {
        for (boolean byOperator : List.of(false, true)) {
            long id = live();
            String ticket = ticket(id);
            say(ticket, SAID);
            List<Long> ids = openIds(id);
            Answer ended =
                    byOperator
                            ? operator.post(
                                    "/api/admin/broadcasts/" + id + "/end", Map.of("note", "이유"))
                            : host.post("/api/broadcasts/" + id + "/end");
            assertThat(ended.data().path("endReason").asText())
                    .isEqualTo(byOperator ? "OPERATOR" : "HOST");
            assertThat(record(id).path("releasedBy").asText()).isEqualTo("ENDED");
            assertThat(record(id).path("releasedAt")).isEqualTo(ended.data().path("endedAt"));
            assertThat(sound(id).path("off").asBoolean()).isFalse();
            assertThat(say(ticket, SAID).status()).isEqualTo(409);
            assertThat(
                            host.post(
                                            "/api/broadcasts/" + id + "/speech-warnings/release",
                                            Map.of("ids", ids))
                                    .status())
                    .isEqualTo(409);
            assertThat(rows(id)).hasSize(1);
        }
    }

    @Test
    @DisplayName("T-179 걸기, 사과, 풀기, 끝내기가 한꺼번에 와도 기록과 상태가 맞는다")
    void sameTime() {
        for (int round = 0; round < 5; round++) {
            long id = live();
            String ticket = ticket(id);
            say(ticket, SAID);
            List<Long> ids = openIds(id);
            boolean ends = round % 2 == 0;
            List<Integer> statuses =
                    IntStream.range(0, 9)
                            .mapToObj(i ->
                                    CompletableFuture.supplyAsync(() ->
                                            switch (i % 4) {
                                                case 0 -> say(ticket, SAID).status();
                                                case 1 -> say(ticket, SORRY).status();
                                                case 2 ->
                                                        host.post(
                                                                        "/api/broadcasts/"
                                                                                + id
                                                                                + "/speech-warnings/release",
                                                                        Map.of("ids", ids))
                                                                .status();
                                                default ->
                                                        ends
                                                                ? host.post(
                                                                                "/api/broadcasts/"
                                                                                        + id
                                                                                        + "/end")
                                                                        .status()
                                                                : say(ticket, SAID).status();
                                            }))
                            .toList()
                            .stream()
                            .map(CompletableFuture::join)
                            .toList();
            assertThat(statuses).isSubsetOf(200, 409);
            long open = rows(id).stream().filter(row -> row.endsWith(" null")).count();
            assertThat(open).isLessThanOrEqualTo(ends ? 0 : 1);
            assertThat(sound(id).path("off").asBoolean()).isEqualTo(open > 0);
        }
    }

    private static void assertHidden(Answer... answers) {
        for (Answer answer : answers) {
            assertThat(answer.status()).isEqualTo(200);
            assertThat(answer.body().toString())
                    .doesNotContain(WORD, "word", "reason", "released", "CORRECTED", "PROFANITY");
        }
    }

    private JsonNode sound(long id) {
        return anyone.get("/api/broadcasts/" + id).data().path("sound");
    }

    private JsonNode warnings(long id) {
        Answer answer = host.get("/api/broadcasts/" + id + "/speech-warnings");
        assertThat(answer.status()).isEqualTo(200);
        return answer.data();
    }

    private List<Long> openIds(long id) {
        return StreamSupport.stream(warnings(id).path("open").spliterator(), false)
                .map(each -> each.path("id").asLong())
                .toList();
    }

    private Answer release(long id, boolean lost) {
        Answer answer =
                host.post(
                        "/api/broadcasts/" + id + "/speech-warnings/release",
                        Map.of("ids", openIds(id), "lost", lost));
        assertThat(answer.status()).isEqualTo(200);
        return answer;
    }

    /** 운영 화면에 나오는 이 방송의 마지막 기록. */
    private JsonNode record(long id) {
        Answer answer = operator.get("/api/admin/broadcasts/speech-warnings");
        assertThat(answer.status()).isEqualTo(200);
        return StreamSupport.stream(answer.data().spliterator(), false)
                .filter(each -> each.path("broadcastId").asLong() == id)
                .reduce((first, last) -> last)
                .orElseThrow();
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

    private List<String> events(long id) {
        return jdbc.sql("SELECT type FROM broadcast_events WHERE broadcast_id = :id ORDER BY id")
                .param("id", id)
                .query(String.class)
                .list();
    }

    /** 종류, 걸린 말, 말한 때, 푼 방법. */
    private List<String> rows(long id) {
        return jdbc.sql(
                        """
                        SELECT kind, word, spoken_at, released_by FROM speech_warnings
                        WHERE broadcast_id = :id ORDER BY id
                        """)
                .param("id", id)
                .query((row, number) ->
                        String.join(
                                " ",
                                row.getString(1),
                                row.getString(2),
                                row.getTimestamp(3).toInstant().toString(),
                                String.valueOf(row.getString(4))))
                .list();
    }
}
