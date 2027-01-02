package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.CurrentMember;
import com.tcomuse.auth.Role;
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
    @Autowired private AiTrialService trials;
    @Autowired private AiBroadcastStore store;
    @Autowired private BroadcastHostService hosts;
    @Autowired private AiHostStage stage;

    private long companyId;
    private Browser company;
    private long longPadding;
    private long longPaddingOption;
    private long shortPadding;

    @BeforeEach
    void members() {
        companyId = fixtures.member(Role.COMPANY);
        company = Browser.as(port, companyId);
        Fixtures.Product longer = fixtures.product(companyId, 129_000, 10);
        longPadding = longer.id();
        longPaddingOption = longer.optionId();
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
        assertThat(
                        company.get("/api/broadcasts/" + made.path("id").asLong())
                                .data()
                                .path("aiHosted")
                                .asBoolean())
                .as("방송 중에 상품을 3D로 돌려 볼 수 있다(#319)")
                .isTrue();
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

        for (String money :
                List.of("오늘만 9,900원이에요.", "23만 9천 원이에요.", "129000 원", "3만 원하고 배송비예요.")) {
            Answer answer = change(id, "s1", Map.of("examples", List.of(money)));
            assertThat(answer.errorCode()).as(money).isEqualTo("VALIDATION_ERROR");
        }
        for (String right :
                List.of("{가격}이에요.", "2027 원피스예요.", "지름 120 원형이에요.", "1000 원하시는 분도 있어요.")) {
            assertThat(change(id, "s1", Map.of("examples", List.of(right))).status())
                    .as(right)
                    .isEqualTo(200);
        }
        assertThat(change(id, "s3", Map.of("examples", List.of("{가격}이에요."))).errorCode())
                .as("상품이 없는 이야기")
                .isEqualTo("VALIDATION_ERROR");
        assertThat(change(id, "s1", Map.of("examples", List.of(" "))).status()).isEqualTo(400);
        assertThat(change(id, "s1", Map.of("examples", List.of("가".repeat(401)))).status())
                .isEqualTo(400);
    }

    @Test
    @DisplayName("T-322-35 일이 생겼을 때 하는 말에는 정해 둔 빈칸만 쓰고 숫자를 적을 수 없다 (R-405)")
    void keepsBlanksInEventLines() {
        long id = written();
        for (String wrong :
                List.of(
                        "3개 남았어요.",
                        "{주문 수}건이 들어왔어요.",
                        "{가격}이에요.",
                        "{상품}이 {재고}개예요.",
                        "{상품이 {남은 수량}개 남았어요.",
                        "{{상품}}이 {남은 수량}개 남았어요.")) {
            Answer answer = change(id, "s4", Map.of("examples", List.of("거의 다 나갔어요.", wrong)));
            assertThat(answer.errorCode()).as(wrong).isEqualTo("VALIDATION_ERROR");
        }

        JsonNode edited =
                change(id, "s4", Map.of("examples", List.of("{상품}은 {남은 수량}개예요.", "거의 다 나갔어요.")))
                        .data();
        assertThat(edited.at("/script/stories/3/examples/0").asText())
                .isEqualTo("{상품}은 {남은 수량}개예요.");
        assertThat(edited.at("/script/stories/3/event").asText())
                .as("고쳐도 어느 일의 말인지 남는다")
                .isEqualTo("LOW_STOCK");
        JsonNode removed = change(id, "s4", Map.of("removed", true)).data();
        assertThat(removed.at("/script/stories/3/removed").asBoolean()).isTrue();
        assertThat(removed.at("/script/stories/3/event").asText()).isEqualTo("LOW_STOCK");
        assertThat(removed.at("/script/stories/0/event").isNull()).as("보통 이야기").isTrue();
    }

    @Test
    @DisplayName("T-322-36 남은 수량은 어느 이야기에도 적을 수 없다. 방송 전에 팔리면 틀린 말이 된다")
    void rejectsCountLeft() {
        long id = written();
        for (String wrong :
                List.of(
                        "코트는 남은 게 하나라 먼저 말씀드려요.",
                        "블랙은 한 벌밖에 안 남았어요.",
                        "하나만 딱 남았어요.",
                        "몇 개 안 남았어요.",
                        "재고가 이제 두 개예요.",
                        "마지막 한 벌이에요.",
                        "두 벌 남은 코트예요.")) {
            for (String story : List.of("s2", "s4")) {
                assertThat(change(id, story, Map.of("examples", List.of(wrong))).errorCode())
                        .as(story + " " + wrong)
                        .isEqualTo("VALIDATION_ERROR");
            }
        }
        for (String right :
                List.of(
                        "주머니가 두 개라 손이 남아요.",
                        "두 개 먹고 남은 건 얼려 두세요.",
                        "남은 반찬 한 개씩 담기 좋아요.",
                        "방송이 얼마 안 남았어요.",
                        "마지막으로 하나만 여쭤볼게요.",
                        "마지막 한 장까지 바삭해요.")) {
            assertThat(change(id, "s2", Map.of("examples", List.of(right))).status())
                    .as(right)
                    .isEqualTo(200);
        }
    }

    @Test
    @DisplayName("T-322-7 승인하기 전에는 켜지지 않고, 승인한 뒤에는 대본을 고칠 수 없다")
    void approves() {
        long id = entrusted();
        String start = "/api/broadcasts/" + id + "/start";
        assertThat(approve(id, tomorrow()).errorCode()).as("대본 없음").isEqualTo("INVALID_STATE");
        write(id);
        Instant chosen = Instant.parse(read(id).path("startsAt").asText());
        stage.setReady(id, true);
        startsAt(id, Duration.ofSeconds(-1));
        assertThat(company.post(start).errorCode())
                .as("시각이 됐고 진행자가 준비됐어도 승인하지 않음")
                .isEqualTo("INVALID_STATE");
        stage.setReady(id, false);
        startsAt(id, Duration.between(Instant.now(), chosen));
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
        assertThat(company.post(start).errorCode())
                .as("정한 시각 전에 손으로 켜기")
                .isEqualTo("INVALID_STATE");
        startsAt(id, Duration.ofSeconds(-1));
        assertThat(company.post(start).errorCode())
                .as("진행자의 첫 소리가 준비되지 않음")
                .isEqualTo("INVALID_STATE");
        stage.setReady(id, true);
        startsAt(id, AiBroadcastStarter.LATEST.plusSeconds(5).negated());
        assertThat(company.post(start).errorCode()).as("정한 시각에서 한참 지남").isEqualTo("INVALID_STATE");
        assertThat(status(id)).isEqualTo("SCHEDULED");

        startsAt(id, Duration.ofSeconds(-1));
        assertThat(company.post(start).status()).isEqualTo(200);
        assertThat(approve(id, tomorrow()).errorCode()).as("이미 켜짐").isEqualTo("INVALID_STATE");
        stage.setReady(id, false);
        assertThat(company.post(start).status()).as("켜진 뒤에는 처음 켠 때를 준다").isEqualTo(200);
    }

    @Test
    @DisplayName("T-322-33 시작 시각은 맡긴 때부터 24시간 뒤로만 고르고, 하루가 지났으면 한 시간만 미룰 수도 있다")
    void needsDayAhead() {
        Instant day = Instant.now().plus(Duration.ofDays(1)).truncatedTo(ChronoUnit.MINUTES);

        Answer soon = entrust(UUID.randomUUID(), request(day.minus(Duration.ofMinutes(1))));
        assertThat(soon.errorCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(soon.body().at("/error/message").asText()).contains("24시간 뒤인", "부터 고를 수 있습니다.");
        assertThat(entrust(UUID.randomUUID(), request(day.plus(Duration.ofMinutes(1)))).status())
                .as("화면이 보여 준 가장 이른 시각")
                .isEqualTo(201);

        long id = written();
        Instant from = Instant.parse(read(id).path("startsFrom").asText());
        assertThat(from).isBetween(day, day.plus(Duration.ofMinutes(2)));
        assertThat(approve(id, from.minus(Duration.ofMinutes(1))).errorCode())
                .as("승인하면서 당기기")
                .isEqualTo("VALIDATION_ERROR");
        assertThat(approve(id, from).data().path("step").asText()).isEqualTo("APPROVED");
        assertThat(approve(id, from.minus(Duration.ofMinutes(1))).errorCode())
                .as("승인한 뒤에 당기기")
                .isEqualTo("VALIDATION_ERROR");

        jdbc.sql(
                        """
                        UPDATE ai_broadcasts SET created_at = created_at - interval '1 day'
                        WHERE broadcast_id = :id
                        """)
                .param("id", id)
                .update();
        Instant hourLater = Instant.now().plus(Duration.ofHours(1)).truncatedTo(ChronoUnit.MILLIS);
        assertThat(approve(id, hourLater).data().path("startsAt").asText())
                .as("맡긴 지 하루가 지난 뒤")
                .isEqualTo(hourLater.toString());
        assertThat(approve(id, Instant.now().minusSeconds(1)).errorCode())
                .as("지난 시각")
                .isEqualTo("VALIDATION_ERROR");
    }

    @Test
    @DisplayName("T-322-8 승인한 방송만 정한 시각에 저절로 켜진다")
    void startsOnTime() {
        long due = approvedAt(Duration.ofSeconds(-1));
        long early = approvedAt(Duration.ofMinutes(1));
        long missed = approvedAt(AiBroadcastStarter.LATEST.plusSeconds(5).negated());
        long unapproved = written();
        startsAt(unapproved, Duration.ofSeconds(-1));
        AiBroadcastStarter starter = new AiBroadcastStarter(store, hosts, stage, true);

        starter.startDue();
        assertThat(status(due)).as("진행자가 아직 준비하지 못했다").isEqualTo("SCHEDULED");
        List.of(due, early, missed, unapproved).forEach(id -> stage.setReady(id, true));
        starter.startDue();
        starter.startDue();

        // 켤 방송을 찾은 뒤, 켜기 전에 기업이 시각을 뒤로 바꿨다.
        hosts.startDue(early, companyId);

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

    @Test
    @DisplayName("T-322-23 켜지기 전까지는 어느 단계에서나 취소할 수 있고, 취소한 방송은 켜지지 않는다")
    void cancels() {
        long reading = entrusted();
        long due = approvedAt(Duration.ofSeconds(-1));
        String search = company.get("/api/search?q=padding").data().path("id").asText();
        assertThat(
                        company.post(
                                        "/api/search/" + search + "/choice",
                                        Map.of("broadcastId", due))
                                .status())
                .isEqualTo(200);

        Browser buyer = Browser.as(port, fixtures.member(Role.BUYER));
        Map<String, Object> chosen =
                Map.of("optionId", longPaddingOption, "quantity", 1, "broadcastId", due);
        assertThat(buyer.post("/api/cart", chosen).status()).isLessThan(300);

        assertThat(cancel(company, reading).status()).isEqualTo(200);
        assertThat(cancel(company, due).status())
                .as("찾은 결과에서 고르거나 장바구니에 담은 사람이 있어도")
                .isEqualTo(200);
        assertThat(
                        jdbc.sql(
                                        """
                                        SELECT count(*) FROM cart_items
                                        WHERE option_id = :option AND broadcast_id IS NULL
                                        """)
                                .param("option", longPaddingOption)
                                .query(Integer.class)
                                .single())
                .as("담은 상품은 남는다")
                .isEqualTo(1);
        stage.setReady(due, true);
        new AiBroadcastStarter(store, hosts, stage, true).startDue();

        assertThat(company.get(PATH + "/" + due).status()).isEqualTo(404);
        assertThat(Browser.visit(port).get("/api/broadcasts/" + due).status()).isEqualTo(404);
        assertThat(company.get("/api/broadcasts/mine").data()).isEmpty();
        assertThat(cancel(company, due).status()).as("두 번 눌러도 다른 것을 지우지 않는다").isEqualTo(404);
    }

    @Test
    @DisplayName("T-322-24 켜진 방송, 영상 통로가 열린 방송, 남의 방송, 사람이 하는 방송은 취소할 수 없다")
    void refusesToCancel() {
        long live = approvedAt(Duration.ofSeconds(-1));
        stage.setReady(live, true);
        company.post("/api/broadcasts/" + live + "/start");
        assertThat(cancel(company, live).errorCode()).isEqualTo("INVALID_STATE");
        assertThat(status(live)).isEqualTo("LIVE");

        long opened = entrusted();
        jdbc.sql(
                        """
                        INSERT INTO broadcast_videos (broadcast_id, channel_arn, stream_key_arn,
                            ingest_endpoint, playback_url, created_at)
                        VALUES (:id, 'arn:' || :id, 'key', 'ingest', 'playback', now())
                        """)
                .param("id", opened)
                .update();
        assertThat(cancel(company, opened).errorCode()).isEqualTo("INVALID_STATE");

        long id = entrusted();
        assertThat(cancel(Browser.as(port, fixtures.member(Role.COMPANY)), id).status())
                .isEqualTo(404);
        assertThat(cancel(Browser.as(port, fixtures.member(Role.SHOWHOST)), id).status())
                .isEqualTo(403);
        assertThat(cancel(Browser.visit(port), id).status()).isEqualTo(401);
        assertThat(step(id)).isEqualTo("READING");
        long byHand = fixtures.scheduledBroadcast(companyId, companyId, Instant.now()).getId();
        assertThat(cancel(company, byHand).status()).isEqualTo(404);
        assertThat(company.get("/api/broadcasts/" + byHand).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("T-322-28 저절로 켜지 않는 서버는 맡기기가 닫혔다고 기업에게만 알려 준다")
    void tellsWhetherItIsOpen() {
        String path = PATH + "/availability";

        assertThat(company.get(path).data().path("open").isBoolean()).isTrue();
        assertThat(company.get(path).data().path("open").asBoolean()).isFalse();
        assertThat(company.get(path).data().path("leadMinutes").asInt()).isEqualTo(1440);
        assertThat(
                        new AiBroadcastController(
                                        null,
                                        true,
                                        Duration.ofDays(1),
                                        new AiTestEventService(null, null, null, true, false),
                                        trials)
                                .availability(new CurrentMember(1, "a@a.test", Role.COMPANY))
                                .data()
                                .open())
                .isTrue();
        assertThat(Browser.as(port, fixtures.member(Role.SHOWHOST)).get(path).status())
                .isEqualTo(403);
        assertThat(Browser.visit(port).get(path).status()).isEqualTo(401);
    }

    // 같은 밀리초까지만 저장된다.
    private static Instant tomorrow() {
        return Instant.now().plus(Duration.ofHours(25)).truncatedTo(ChronoUnit.SECONDS);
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
                          "analysis": {"now": [], "plan": "가벼운 것부터 소개해요.", "order": [2, 1], "worries": ["무겁지 않나"]},
                          "stories": [
                            {"id": "s1", "productId": 1, "topic": "가격", "must": ["price"],
                             "facts": ["p1.price"], "when": ["처음 꺼낼 때"], "examples": ["{가격}이에요."],
                             "edited": false, "removed": false},
                            {"id": "s2", "productId": 1, "topic": "가벼움", "must": [],
                             "facts": ["p1.무게"], "when": ["무게를 물었을 때"], "examples": ["가벼워요."],
                             "edited": false, "removed": false},
                            {"id": "s3", "productId": null, "topic": "잡담", "must": [],
                             "facts": [], "when": ["채팅이 조용할 때"], "examples": ["뭐 타고 출근하세요?"],
                             "edited": false, "removed": false},
                            {"id": "s4", "productId": null, "topic": "남은 수량", "must": [],
                             "facts": [], "when": ["남은 수량이 적을 때"], "examples": ["{남은 수량}개 남았어요."],
                             "edited": false, "removed": false, "event": "LOW_STOCK"}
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

    private static Answer cancel(Browser who, long id) {
        return who.delete(PATH + "/" + id);
    }

    private JsonNode read(long id) {
        return company.get(PATH + "/" + id).data();
    }

    private String step(long id) {
        return read(id).path("step").asText();
    }

    private String status(long id) {
        return read(id).path("status").asText();
    }
}
