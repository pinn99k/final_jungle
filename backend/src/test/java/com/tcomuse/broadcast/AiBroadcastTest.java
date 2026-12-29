package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.global.realtime.RealtimePublisher;
import com.tcomuse.product.ProductCatalogQuery;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class AiBroadcastTest {

    private static final String PATH = "/api/ai-broadcasts";

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private AiBroadcastStore store;
    @Autowired private BroadcastHostService hosts;
    @Autowired private BroadcastProductStore onSale;
    @Autowired private ProductCatalogQuery catalog;
    @Autowired private AiHostVoices voices;
    @Autowired private AiHostStage stage;
    @Autowired private RealtimePublisher publisher;

    private long companyId;
    private Browser company;
    private long longPadding;
    private long shortPadding;

    @BeforeEach
    void members() {
        companyId = fixtures.member(Role.COMPANY);
        company = Browser.as(port, companyId);
        longPadding = fixtures.product(companyId, 129_000, 10).id();
        shortPadding = fixtures.product(companyId, 89_900, 5).id();
    }

    @Test
    @DisplayName("T-322-1 상품과 시각을 골라 맡기면 기업의 방송이 생기고, AI가 상품을 읽는 중이다")
    void entrusts() {
        Instant startsAt = tomorrow();

        Answer answer = entrust(UUID.randomUUID(), request(startsAt));

        assertThat(answer.status()).isEqualTo(201);
        JsonNode made = answer.data();
        assertThat(made.path("title").asText()).isEqualTo("겨울 패딩 모음");
        assertThat(made.path("step").asText()).isEqualTo("READING");
        assertThat(Instant.parse(made.path("startsAt").asText())).isEqualTo(startsAt);
        assertThat(made.path("products").findValuesAsText("id"))
                .containsExactly("" + longPadding, "" + shortPadding);
        assertThat(made.at("/products/0/price").asInt()).isEqualTo(129_000);
        assertThat(company.get(PATH + "/" + made.path("id").asLong()).data()).isEqualTo(made);
        JsonNode mine = company.get("/api/broadcasts/mine").data().get(0);
        assertThat(mine.path("hostId").asLong()).isEqualTo(companyId);
        assertThat(mine.at("/ai/step").asText()).isEqualTo("READING");
        assertThat(mine.at("/ai/startsAt")).isEqualTo(made.path("startsAt"));
    }

    @Test
    @DisplayName("T-322-2 맡기기를 여러 번 한꺼번에 눌러도 방송은 하나이고 같은 답이 온다")
    void entrustsOnce() {
        UUID requestId = UUID.randomUUID();
        Map<String, Object> request = request(tomorrow());

        List<CompletableFuture<Answer>> presses =
                IntStream.range(0, 8)
                        .mapToObj(i ->
                                CompletableFuture.supplyAsync(() -> entrust(requestId, request)))
                        .toList();
        List<Answer> answers = presses.stream().map(CompletableFuture::join).toList();

        assertThat(answers).extracting(Answer::status).containsOnly(201);
        assertThat(answers).extracting(Answer::data).containsOnly(answers.getFirst().data());
        assertThat(company.get("/api/broadcasts/mine").data()).hasSize(1);
        request.put("title", "다른 방송");
        assertThat(entrust(requestId, request).errorCode()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
        request.put("title", "겨울 패딩 모음");
        assertThat(entrust(UUID.randomUUID(), request).errorCode()).isEqualTo("BROADCAST_EXISTS");
    }

    @Test
    @DisplayName("T-322-3 잘못 고른 상품과 시각으로는 맡길 수 없다")
    void rejectsWrongValues() {
        Instant now = Instant.now();
        long others = fixtures.product(1_000, 1).id();
        List<Map<String, Object>> wrong =
                List.of(
                        Map.of("title", " "),
                        Map.of("productIds", List.of()),
                        Map.of("productIds", List.of(longPadding, longPadding)),
                        Map.of("startsAt", now.minusSeconds(1).toString()),
                        Map.of("startsAt", now.plus(Duration.ofDays(366)).toString()));

        for (Map<String, Object> change : wrong) {
            Map<String, Object> request = request(tomorrow());
            request.putAll(change);
            assertThat(entrust(UUID.randomUUID(), request).errorCode())
                    .as("%s", change)
                    .isEqualTo("VALIDATION_ERROR");
        }
        Map<String, Object> stolen = request(tomorrow());
        stolen.put("productIds", List.of(longPadding, others));
        assertThat(entrust(UUID.randomUUID(), stolen).status()).isEqualTo(404);
        assertThat(company.get("/api/broadcasts/mine").data()).isEmpty();
    }

    @Test
    @DisplayName("T-322-4 빈칸을 채워 보내면 대본을 쓰기 시작하고, 비운 것은 모르는 것으로 남는다")
    void answers() {
        long id = entrusted();
        Map<String, Object> written =
                Map.of(
                        "answers",
                        List.of(
                                Map.of("id", "q1", "answer", " 네, 지퍼로 뗄 수 있어요. "),
                                Map.of("id", "q2", "answer", "  ")));
        assertThat(company.post(PATH + "/" + id + "/answers", written).errorCode())
                .as("AI가 아직 묻지 않음")
                .isEqualTo("INVALID_STATE");
        ask(id);
        assertThat(step(id)).isEqualTo("ASKING");

        Answer answer = company.post(PATH + "/" + id + "/answers", written);

        assertThat(answer.data().path("step").asText()).isEqualTo("WRITING");
        assertThat(answer.data().at("/questions/0/answer").asText()).isEqualTo("네, 지퍼로 뗄 수 있어요.");
        assertThat(answer.data().at("/questions/1/answer").isNull()).isTrue();
        // 답을 못 받아 다시 보내도 같은 답이 오고, 다른 답으로는 바꿀 수 없다.
        assertThat(company.post(PATH + "/" + id + "/answers", written).data())
                .isEqualTo(answer.data());
        assertThat(
                        company.post(PATH + "/" + id + "/answers", Map.of("answers", List.of()))
                                .errorCode())
                .isEqualTo("INVALID_STATE");
    }

    @Test
    @DisplayName("T-322-5 말투 예시를 고치고, 빼고, 다시 넣는다. 꼭 할 말은 뺄 수 없다")
    void changes() {
        long id = written();

        JsonNode edited = change(id, "s2", Map.of("examples", List.of(" 960g이에요. ", ""))).data();
        assertThat(edited.at("/script/stories/1/examples"))
                .extracting(JsonNode::asText)
                .containsExactly("960g이에요.");
        assertThat(edited.at("/script/stories/1/edited").asBoolean()).isTrue();
        assertThat(edited.at("/script/stories/0/edited").asBoolean()).isFalse();
        assertThat(edited.at("/script/analysis/plan").asText()).isEqualTo("가벼운 것부터 소개해요.");

        JsonNode removed = change(id, "s2", Map.of("removed", true)).data();
        assertThat(removed.at("/script/stories/1/removed").asBoolean()).isTrue();
        assertThat(removed.at("/script/stories/1/examples/0").asText()).isEqualTo("960g이에요.");
        assertThat(
                        change(id, "s2", Map.of("removed", false))
                                .data()
                                .at("/script/stories/1/removed")
                                .asBoolean())
                .isFalse();

        assertThat(change(id, "s1", Map.of("removed", true)).errorCode())
                .isEqualTo("VALIDATION_ERROR");
        assertThat(change(id, "s9", Map.of("removed", true)).status()).isEqualTo(404);
    }

    @Test
    @DisplayName("T-322-6 예시에 가격을 숫자로 적을 수 없다 (R-405)")
    void rejectsMoney() {
        long id = written();

        for (String money : List.of("오늘만 9,900원이에요.", "23만 9천 원이에요.", "129000 원")) {
            Answer answer = change(id, "s1", Map.of("examples", List.of(money)));
            assertThat(answer.errorCode()).as(money).isEqualTo("VALIDATION_ERROR");
        }
        assertThat(change(id, "s1", Map.of("examples", List.of("{가격}이에요."))).status())
                .isEqualTo(200);
        assertThat(change(id, "s3", Map.of("examples", List.of("{가격}이에요."))).errorCode())
                .as("상품이 없는 이야기")
                .isEqualTo("VALIDATION_ERROR");
        assertThat(change(id, "s1", Map.of("examples", List.of(" "))).status()).isEqualTo(400);
        assertThat(change(id, "s1", Map.of("examples", List.of("가".repeat(401)))).status())
                .isEqualTo(400);
    }

    @Test
    @DisplayName("T-322-7 승인하기 전에는 켜지지 않고, 승인한 뒤에는 대본을 고칠 수 없다")
    void approves() {
        long id = entrusted();
        String start = "/api/broadcasts/" + id + "/start";
        assertThat(approve(id, tomorrow()).errorCode()).as("대본 없음").isEqualTo("INVALID_STATE");
        write(id);
        assertThat(company.post(start).errorCode()).isEqualTo("INVALID_STATE");
        assertThat(approve(id, Instant.now().minusSeconds(1)).errorCode())
                .as("시작 시각이 지남")
                .isEqualTo("VALIDATION_ERROR");
        assertThat(step(id)).isEqualTo("REVIEWING");

        assertThat(approve(id, tomorrow()).data().path("step").asText()).isEqualTo("APPROVED");

        assertThat(change(id, "s2", Map.of("removed", true)).errorCode())
                .isEqualTo("INVALID_STATE");
        Instant later = tomorrow().plus(Duration.ofHours(1));
        assertThat(approve(id, later).data().path("startsAt").asText())
                .as("다시 승인하면 시각이 바뀐다")
                .isEqualTo(later.toString());
        assertThat(company.post(start).status()).isEqualTo(200);
        assertThat(approve(id, tomorrow()).errorCode()).as("이미 켜짐").isEqualTo("INVALID_STATE");
    }

    @Test
    @DisplayName("T-322-8 승인한 방송만 정한 시각에 저절로 켜진다")
    void startsOnTime() {
        long due = approvedAt(Duration.ofSeconds(-1));
        long early = approvedAt(Duration.ofMinutes(1));
        long missed = approvedAt(AiBroadcastStarter.LATEST.plusSeconds(5).negated());
        long unapproved = written();
        startsAt(unapproved, Duration.ofSeconds(-1));
        AiBroadcastStarter starter = new AiBroadcastStarter(store, hosts);

        starter.startDue();
        starter.startDue();

        assertThat(status(due)).isEqualTo("LIVE");
        assertThat(List.of(status(early), status(missed), status(unapproved)))
                .containsOnly("SCHEDULED");
        assertThat(
                        jdbc.sql(
                                        """
                                        SELECT count(*) FROM broadcast_events
                                        WHERE broadcast_id = :id AND type = 'STARTED'
                                        """)
                                .param("id", due)
                                .query(Integer.class)
                                .single())
                .isEqualTo(1);
    }

    @Test
    @DisplayName("T-315-8 켜진 방송에서 진행자가 말하고 상품을 넘기며, 40분이 지나면 인사하고 끝낸다")
    void hostsShow() throws InterruptedException {
        long id = approvedAt(Duration.ofSeconds(-1));
        jdbc.sql(
                        """
                        UPDATE ai_broadcasts SET script = replace(script::text, '"productId": 1',
                            '"productId": ' || :product)::jsonb WHERE broadcast_id = :id
                        """)
                .param("product", longPadding)
                .param("id", id)
                .update();
        long byPerson = fixtures.liveBroadcast(Instant.now()).getId();
        new AiBroadcastStarter(store, hosts).startDue();
        AiHostRunner runner =
                new AiHostRunner(store, onSale, catalog, hosts, voices, stage, publisher);

        runner.run();
        JsonNode first = watch(id);
        assertThat(first.path("aiHosted").asBoolean()).isTrue();
        assertThat(first.at("/hostLine/text").asText()).isEqualTo("129,000원이에요.");
        assertThat(first.at("/current/productId").asLong()).isEqualTo(longPadding);
        assertThat(first.at("/hostLine/audioUrl").isNull()).isTrue();
        assertThat(watch(byPerson).path("aiHosted").asBoolean()).isFalse();
        assertThat(watch(byPerson).path("hostLine").isNull()).isTrue();

        long asked =
                jdbc.sql(
                                """
                                INSERT INTO chat_messages (broadcast_id, member_id, client_id, body, offset_ms, sent_at)
                                VALUES (:id, :member, gen_random_uuid(), '얼마예요?', 0, now()) RETURNING id
                                """)
                        .param("id", id)
                        .param("member", companyId)
                        .query(Long.class)
                        .single();
        until(runner, () -> !watch(id).path("hostReplies").isEmpty());
        JsonNode reply = watch(id).path("hostReplies").get(0);
        assertThat(reply.path("after").asLong()).isEqualTo(asked);
        assertThat(reply.path("body").asText()).isEqualTo("129,000원이에요.");
        assertThat(reply.path("id")).isEqualTo(watch(id).at("/hostLine/id"));

        until(runner, () -> watch(id).at("/hostLine/text").asText().equals("가벼워요."));

        jdbc.sql("UPDATE broadcasts SET started_at = :at WHERE id = :id")
                .param("at", Timestamp.from(Instant.now().minus(AiHostRunner.SHOW).minusSeconds(1)))
                .param("id", id)
                .update();
        until(runner, () -> status(id).equals("ENDED"));
        runner.run();
        assertThat(watch(id).path("endReason").asText()).isEqualTo("HOST");
        assertThat(watch(id).path("hostLine").isNull()).isTrue();
        assertThat(watch(id).path("hostReplies").isEmpty()).isTrue();
        assertThat(watch(byPerson).path("status").asText()).isEqualTo("LIVE");
    }

    private JsonNode watch(long id) {
        return Browser.visit(port).get("/api/broadcasts/" + id).data();
    }

    /** 말하는 시간이 지나야 다음 말을 하므로 될 때까지 돌린다. */
    private static void until(AiHostRunner runner, BooleanSupplier done)
            throws InterruptedException {
        Instant limit = Instant.now().plusSeconds(30);
        while (!done.getAsBoolean()) {
            assertThat(Instant.now()).isBefore(limit);
            Thread.sleep(200);
            runner.run();
        }
    }

    @Test
    @DisplayName("T-322-9 맡긴 기업만 보고 바꾼다")
    void onlyOwner() {
        long id = written();
        Browser other = Browser.as(port, fixtures.member(Role.COMPANY));
        Browser host = Browser.as(port, fixtures.member(Role.SHOWHOST));
        Map<String, Object> approval = Map.of("startsAt", tomorrow().toString());

        assertThat(other.get(PATH + "/" + id).status()).isEqualTo(404);
        assertThat(other.post(PATH + "/" + id + "/approval", approval).status()).isEqualTo(404);
        assertThat(other.post(PATH + "/" + id + "/stories/s2", Map.of("removed", true)).status())
                .isEqualTo(404);
        assertThat(other.post(PATH + "/" + id + "/answers", Map.of("answers", List.of())).status())
                .isEqualTo(404);
        assertThat(host.get(PATH + "/" + id).status()).isEqualTo(403);
        assertThat(host.post(PATH + "/" + id + "/approval", approval).status()).isEqualTo(403);
        assertThat(Browser.visit(port).get(PATH + "/" + id).status()).isEqualTo(401);
        assertThat(step(id)).isEqualTo("REVIEWING");
        long byHand = fixtures.scheduledBroadcast(companyId, companyId, Instant.now()).getId();
        assertThat(company.get(PATH + "/" + byHand).status()).as("사람이 하는 방송").isEqualTo(404);
    }

    // 같은 밀리초까지만 저장된다.
    private static Instant tomorrow() {
        return Instant.now().plus(Duration.ofDays(1)).truncatedTo(ChronoUnit.SECONDS);
    }

    private Map<String, Object> request(Instant startsAt) {
        return new HashMap<>(
                Map.of(
                        "title", "겨울 패딩 모음",
                        "productIds", List.of(longPadding, shortPadding),
                        "startsAt", startsAt.toString()));
    }

    private Answer entrust(UUID requestId, Map<String, Object> request) {
        return company.post(requestId, PATH, request);
    }

    private long entrusted() {
        Map<String, Object> request = request(tomorrow());
        request.put("title", "방송 " + UUID.randomUUID());
        return entrust(UUID.randomUUID(), request).data().path("id").asLong();
    }

    /** AI가 물을 것을 찾은 뒤. */
    private void ask(long id) {
        jdbc.sql(
                        """
                        UPDATE ai_broadcasts SET questions = '[
                          {"id": "q1", "productId": 1, "question": "모자를 뗄 수 있나요?", "answer": null},
                          {"id": "q2", "productId": null, "question": "언제 보내 주시나요?", "answer": null}
                        ]' WHERE broadcast_id = :id
                        """)
                .param("id", id)
                .update();
    }

    /** AI가 대본을 다 쓴 뒤. */
    private void write(long id) {
        ask(id);
        jdbc.sql(
                        """
                        UPDATE ai_broadcasts SET answered_at = now(), script = '{
                          "analysis": {"now": [], "plan": "가벼운 것부터 소개해요.", "worries": ["무겁지 않나"]},
                          "stories": [
                            {"id": "s1", "productId": 1, "topic": "가격", "must": ["price"],
                             "facts": ["p1.price"], "when": ["처음 꺼낼 때"], "examples": ["{가격}이에요."],
                             "edited": false, "removed": false},
                            {"id": "s2", "productId": 1, "topic": "가벼움", "must": [],
                             "facts": ["p1.무게"], "when": ["무게를 물었을 때"], "examples": ["가벼워요."],
                             "edited": false, "removed": false},
                            {"id": "s3", "productId": null, "topic": "잡담", "must": [],
                             "facts": [], "when": ["채팅이 조용할 때"], "examples": ["뭐 타고 출근하세요?"],
                             "edited": false, "removed": false}
                          ]}' WHERE broadcast_id = :id
                        """)
                .param("id", id)
                .update();
    }

    private long written() {
        long id = entrusted();
        write(id);
        return id;
    }

    private long approvedAt(Duration fromNow) {
        long id = written();
        assertThat(approve(id, tomorrow()).status()).isEqualTo(200);
        startsAt(id, fromNow);
        return id;
    }

    private void startsAt(long id, Duration fromNow) {
        jdbc.sql("UPDATE ai_broadcasts SET starts_at = :at WHERE broadcast_id = :id")
                .param("at", Timestamp.from(Instant.now().plus(fromNow)))
                .param("id", id)
                .update();
    }

    private Answer change(long id, String storyId, Map<String, Object> change) {
        return company.post(PATH + "/" + id + "/stories/" + storyId, change);
    }

    private Answer approve(long id, Instant startsAt) {
        return company.post(PATH + "/" + id + "/approval", Map.of("startsAt", startsAt.toString()));
    }

    private String step(long id) {
        return company.get(PATH + "/" + id).data().path("step").asText();
    }

    private String status(long id) {
        return company.get(PATH + "/" + id).data().path("status").asText();
    }
}
