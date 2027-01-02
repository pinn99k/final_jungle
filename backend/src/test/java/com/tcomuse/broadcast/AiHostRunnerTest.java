package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.tcomuse.auth.Role;
import com.tcomuse.broadcast.AiTestEventService.Kind;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.realtime.RealtimePublisher;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import com.tcomuse.support.LiveSocket;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

/** 진짜 ai-engine 대신, 정해 둔 답을 주는 서버로 본다. */
@IntegrationTest
class AiHostRunnerTest {

    private static final String KEY = "0123456789abcdef0123456789abcdef";

    private static final String QUIET =
            "{\"state\": \"%s\", \"trouble\": null, \"news\": [], \"preload\": []}";

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private ObjectMapper json;
    @Autowired private AiBroadcastStore store;
    @Autowired private BroadcastProductStore products;
    @Autowired private AiHostBriefing briefing;
    @Autowired private RecentClicks clicks;
    @Autowired private ModelReactions models;
    @Autowired private BroadcastHostService hosts;
    @Autowired private AiHostStage stage;
    @Autowired private RealtimePublisher publisher;
    @Autowired private BroadcastRepository broadcasts;

    private final List<JsonNode> prepared = new CopyOnWriteArrayList<>();
    private final List<JsonNode> beats = new CopyOnWriteArrayList<>();
    private final List<String> sounds = new CopyOnWriteArrayList<>();
    private volatile String answer = QUIET.formatted("preparing");
    private volatile int status = 200;
    private volatile int prepareStatus = 202;
    private volatile int prepareDelay;
    private volatile boolean hangUp;

    private HttpServer server;
    private AiTestEventService tests;
    private AiHostRunner runner;
    private AiHostEngine engine;
    private Browser viewer;
    private Product padding;
    private Product knit;
    private long companyId;
    private long id;

    @BeforeEach
    void start() throws IOException {
        listen(new InetSocketAddress("127.0.0.1", 0));
        engine = new AiHostEngine("http://127.0.0.1:" + server.getAddress().getPort());
        tests = new AiTestEventService(broadcasts, products, stage, true, true);
        runner = newRunner();
        // 다른 시험이 남긴 방송을 진행하지 않게 한다.
        jdbc.sql(
                        """
                        UPDATE broadcasts SET status = 'ENDED', ended_at = now(), end_reason = 'HOST'
                        WHERE status = 'LIVE' AND id IN (SELECT broadcast_id FROM ai_broadcasts)
                        """)
                .update();
        jdbc.sql("UPDATE ai_broadcasts SET starts_at = now() + interval '1 day'").update();

        companyId = fixtures.member(Role.COMPANY);
        padding = fixtures.product(companyId, 129_000, 10);
        knit = fixtures.product(companyId, 39_900, 5);
        viewer = Browser.visit(port);
        id = approved(Duration.ofMinutes(4));
    }

    @AfterEach
    void stop() {
        stage.clear(id);
        server.stop(0);
    }

    @Test
    @DisplayName("T-315-1 시작 전에 승인한 대본과 지금 가격, 재고로 준비하고, 첫 이야기의 소리가 있어야 켠다")
    void opensOnlyWhenReady() {
        startsAt(Duration.ofMinutes(6));
        runner.run();
        assertThat(prepared).as("아직 이르다").isEmpty();

        startsAt(Duration.ofSeconds(-1));
        AiBroadcastStarter starter = new AiBroadcastStarter(store, hosts, stage);
        runner.run();
        runner.run();
        starter.startDue();

        assertThat(prepared).as("한 번만 준비시킨다").hasSize(1);
        JsonNode sent = prepared.getFirst();
        assertThat(sent.path("company").asText()).isEqualTo(Fixtures.nicknameOf(companyId));
        assertThat(sent.path("minutes").asDouble()).isEqualTo(40);
        assertThat(sent.at("/products/0/price").asInt()).isEqualTo(129_000);
        assertThat(sent.at("/products/0/options/0/stock").asInt()).isEqualTo(10);
        assertThat(sent.path("stories").findValuesAsText("id"))
                .as("기업이 뺀 이야기는 보내지 않는다")
                .containsExactly("s1", "s4");
        assertThat(sent.at("/stories/1/event").asText()).isEqualTo("LOW_STOCK");
        assertThat(isLive()).isFalse();

        answer = QUIET.formatted("ready");
        runner.run();
        starter.startDue();
        assertThat(isLive()).isTrue();
        assertThat(beats.getLast().path("open").asBoolean()).isFalse();
        runner.run();
        assertThat(beats.getLast().path("open").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("T-315-1 준비됐던 진행자와 말이 끊기면, 다시 준비됐다고 할 때까지 저절로도 손으로도 켜지지 않는다")
    void staysClosedWhileUnreachable() throws IOException {
        startsAt(Duration.ofSeconds(-1));
        AiBroadcastStarter starter = new AiBroadcastStarter(store, hosts, stage);
        Browser company = Browser.as(port, companyId);
        String start = "/api/broadcasts/" + id + "/start";
        answer = QUIET.formatted("ready");
        runner.run();
        assertThat(stage.isReady(id)).isTrue();

        InetSocketAddress address = server.getAddress();
        server.stop(0);
        runner.run();
        starter.startDue();
        assertThat(isLive()).as("ai-engine이 꺼져 저절로 켜지지 않음").isFalse();
        assertThat(company.post(start).errorCode()).as("손으로 켜기").isEqualTo("INVALID_STATE");

        answer = QUIET.formatted("preparing");
        listen(address);
        runner.run();
        starter.startDue();
        assertThat(isLive()).as("살아났지만 아직 준비하는 중").isFalse();

        answer = QUIET.formatted("ready");
        runner.run();
        status = 503;
        runner.run();
        starter.startDue();
        assertThat(isLive()).as("답은 왔지만 고장").isFalse();

        status = 200;
        runner.run();
        starter.startDue();
        assertThat(isLive()).isTrue();
    }

    @Test
    @DisplayName("T-320-5 30초 간격으로 상품과 반응 종류와 수만 진행자에게 보낸다")
    void anonymousReactions() {
        open();
        Instant now = Instant.now();
        for (int i = 0; i < 5; i++) {
            models.remember(
                    id,
                    new BroadcastClickController.Click(
                            UUID.randomUUID(),
                            UUID.randomUUID(),
                            BroadcastClickController.Type.MODEL_LEFT,
                            padding.id()),
                    now);
        }
        runner.run(now.plusSeconds(1));
        assertThat(beats.getLast().has("reactions")).isFalse();
        runner.run(now.plusSeconds(31));
        JsonNode reactions = beats.getLast().path("reactions");
        assertThat(reactions.size()).isEqualTo(1);
        JsonNode item = reactions.get(0);
        assertThat(item.size()).isEqualTo(3);
        assertThat(item.path("type").asText()).isEqualTo("MODEL_LEFT");
        assertThat(item.path("productId").asLong()).isEqualTo(padding.id());
        assertThat(item.path("visitorCount").asLong()).isEqualTo(5);
    }

    @Test
    @DisplayName("T-315-2 진행자의 말은 소리의 주소와 함께 모두에게 가고, 나중에 들어온 사람도 하던 말부터 본다")
    void relaysLines() {
        open();
        BlockingQueue<JsonNode> news = viewer.connect().listenBroadcast(id);
        answer =
                """
                {"state": "live", "trouble": null, "preload": ["%s"], "news": [
                  {"seq": 1, "type": "line", "agoMs": 200, "id": "1", "text": "이건 무릎을 덮어요.",
                   "sounds": [{"key": "%s", "ms": 9000}], "durationMs": 9000,
                   "faces": [{"atMs": 0, "emotion": "happy"}], "energy": 1.0, "gesture": "show",
                   "productId": %d, "replyTo": null, "chatIds": []}]}
                """
                        .formatted(KEY, KEY, padding.id());

        runner.run();

        String url = "/api/broadcasts/" + id + "/host-sounds/" + KEY;
        // 한꺼번에 보낸 소식은 차례가 바뀌어 올 수 있다.
        Map<String, JsonNode> came =
                Stream.generate(() -> LiveSocket.next(news))
                        .limit(3)
                        .collect(
                                Collectors.toMap(each -> each.path("type").asText(), each -> each));
        assertThat(came).containsOnlyKeys("HOST_SOUNDS", "HOST_LINE", "PRODUCT_CHANGED");
        assertThat(came.get("HOST_SOUNDS").at("/data/urls/0").asText()).isEqualTo(url);
        JsonNode line = came.get("HOST_LINE");
        assertThat(line.at("/data/sounds/0/url").asText()).isEqualTo(url);
        assertThat(line.at("/data/startsInMs").asLong()).isEqualTo(AiHostRunner.LEAD_MS - 200);
        assertThat(line.at("/data/faces/0/emotion").asText()).isEqualTo("happy");
        assertThat(came.get("PRODUCT_CHANGED").at("/data/productId").asLong())
                .as("보여 주는 상품이 소개하는 상품이 된다")
                .isEqualTo(padding.id());

        JsonNode host = viewer.get("/api/broadcasts/" + id).data().path("host");
        assertThat(host.at("/line/id").asText()).isEqualTo("1");
        assertThat(host.at("/line/startsInMs").asLong()).isLessThan(AiHostRunner.LEAD_MS - 200);
        assertThat(host.at("/sounds/0").asText()).isEqualTo(url);

        answer =
                """
                {"state": "live", "trouble": null, "preload": ["%s"], "news": [
                  {"seq": 2, "type": "cut", "agoMs": 0, "id": "1", "afterMs": 0}]}
                """
                        .formatted(KEY);
        runner.run();
        assertThat(beats.getLast().path("seen").asLong()).isEqualTo(1);
        JsonNode cut = LiveSocket.next(news);
        assertThat(cut.path("type").asText()).isEqualTo("HOST_CUT");
        assertThat(cut.at("/data/lineId").asText()).isEqualTo("1");
        long human = fixtures.liveBroadcast(Instant.now()).getId();
        assertThat(viewer.get("/api/broadcasts/" + human).data().path("host").isNull())
                .as("사람이 하는 방송")
                .isTrue();
    }

    @Test
    @DisplayName("T-315-3 채팅, 입장, 주문, 재고, 가격이 바뀐 것을 한 번씩 알리고, 못 알렸으면 다시 알린다")
    void tellsWhatHappened() {
        open();
        long buyer = fixtures.member(Role.BUYER);
        long chat = chat(buyer, "모자 있어요?");
        enter();
        enter();
        order(buyer, padding, "PAID");
        order(buyer, knit, "PENDING");
        jdbc.sql("UPDATE product_options SET stock = 0 WHERE id = :id")
                .param("id", knit.optionId())
                .update();
        fixtures.changePrice(padding, 99_000);

        status = 503;
        runner.run();
        status = 200;
        runner.run();

        JsonNode events = beats.getLast().path("events");
        assertThat(events.findValuesAsText("type"))
                .containsExactlyInAnyOrder("chat", "join", "order", "stock", "price");
        for (JsonNode event : events) {
            switch (event.path("type").asText()) {
                case "chat" -> {
                    assertThat(event.path("id").asLong()).isEqualTo(chat);
                    assertThat(event.path("text").asText()).isEqualTo("모자 있어요?");
                    assertThat(event.path("name").asText()).isEqualTo(Fixtures.nicknameOf(buyer));
                }
                case "join" -> assertThat(event.path("count").asInt()).isEqualTo(2);
                case "order" -> {
                    assertThat(event.path("productId").asLong()).isEqualTo(padding.id());
                    assertThat(event.has("name")).as("산 사람은 알리지 않는다").isFalse();
                }
                case "stock" -> {
                    assertThat(event.path("productId").asLong()).isEqualTo(knit.id());
                    assertThat(event.at("/options/0/stock").asInt()).isZero();
                }
                default -> assertThat(event.path("price").asInt()).isEqualTo(99_000);
            }
        }
        runner.run();
        assertThat(beats.getLast().path("events")).isEmpty();
    }

    @Test
    @DisplayName("T-315-3 들었는데 답이 끊긴 묶음은 같은 번호로 그대로 다시 보내고, 그사이 생긴 일은 다음 번호로 보낸다")
    void repeatsTheSameBatch() {
        open();
        long first = beats.getLast().path("turn").asLong();
        long buyer = fixtures.member(Role.BUYER);
        enter();
        order(buyer, padding, "PAID");
        hangUp = true; // 들었지만 답을 보내기 전에 연결이 끊겼다
        runner.run();
        JsonNode lost = beats.getLast();
        assertThat(lost.path("turn").asLong()).isEqualTo(first + 1);
        assertThat(lost.path("events").findValuesAsText("type")).containsExactly("join", "order");

        enter();
        order(buyer, knit, "PAID");
        runner.run();
        assertThat(beats.getLast().path("turn")).isEqualTo(lost.path("turn"));
        assertThat(beats.getLast().path("events")).isEqualTo(lost.path("events"));

        hangUp = false;
        runner.run();
        assertThat(beats.getLast().path("turn")).isEqualTo(lost.path("turn"));
        runner.run();
        JsonNode next = beats.getLast();
        assertThat(next.path("turn").asLong()).isEqualTo(first + 2);
        assertThat(next.path("events").findValuesAsText("type")).containsExactly("join", "order");
        assertThat(next.at("/events/0/count").asInt()).isEqualTo(1);
        assertThat(next.at("/events/1/productId").asLong()).isEqualTo(knit.id());
        runner.run();
        assertThat(beats.getLast().path("events")).isEmpty();
    }

    @Test
    @DisplayName("T-315-3 한 번에 여러 가지를 산 주문은 하나로 세고, 따로 산 주문은 따로 센다")
    void countsOrdersNotItems() {
        open();
        long buyer = fixtures.member(Role.BUYER);
        List<Long> options =
                List.of(padding.optionId(), option(padding), option(padding), knit.optionId());
        order(buyer, options, padding.price() * 3 + knit.price(), "PAID");
        runner.run();
        assertThat(soldNow()).as("한 주문에 네 가지").containsExactly(padding.id());

        order(buyer, padding, "PAID");
        order(buyer, padding, "PAID");
        order(buyer, knit, "PAID");
        runner.run();
        assertThat(soldNow())
                .as("서로 다른 주문 셋")
                .containsExactly(padding.id(), padding.id(), knit.id());
        runner.run();
        assertThat(soldNow()).isEmpty();
    }

    @Test
    @DisplayName("T-315-43 밀린 채팅은 ai-engine이 받는 수만큼 나눠 차례대로 모두 보낸다")
    void splitsManyChats() {
        open();
        long buyer = fixtures.member(Role.BUYER);
        int most = AiHostEngine.MOST_EVENTS;
        List<Long> sent = new ArrayList<>();
        IntStream.range(0, most + 1).forEach(i -> sent.add(chat(buyer, "밀린 글 " + i)));
        enter();
        int before = beats.size();
        runner.run();
        runner.run();
        runner.run();

        List<JsonNode> batches =
                beats.subList(before, beats.size()).stream().map(b -> b.path("events")).toList();
        assertThat(batches).extracting(JsonNode::size).containsExactly(most, 2, 0);
        assertThat(batches.getFirst().at("/0/type").asText()).as("채팅에 밀리지 않는다").isEqualTo("join");
        assertThat(batches.stream().flatMap(b -> b.findValues("id").stream()).map(JsonNode::asLong))
                .containsExactlyElementsOf(sent);
    }

    @Test
    @DisplayName("T-315-4 손님에게 한 답은 물은 글 뒤에 놓이고, 이어서 한 답은 한 글로 합친다")
    void putsRepliesInChat() {
        open();
        long chat = chat(fixtures.member(Role.BUYER), "모자 있어요?");
        String line =
                """
                {"seq": %d, "type": "line", "agoMs": 0, "id": "%d", "text": "%s", "sounds": [],
                 "durationMs": 1000, "faces": [], "energy": 1.0, "gesture": "nod",
                 "productId": null, "replyTo": {"nickname": "지민", "text": "모자 있어요?"},
                 "chatIds": [%d]}
                """;
        answer =
                "{\"state\": \"live\", \"trouble\": null, \"preload\": [], \"news\": [%s, %s, %s]}"
                        .formatted(
                                line.formatted(1, 1, "모자는 없어요.", chat),
                                line.formatted(2, 2, "대신 깃이 높아요.", chat),
                                """
                                {"seq": 3, "type": "reply", "agoMs": 0, "id": "n3", "to": ["지민", "수아"],
                                 "text": "배송은 화면 아래에 있어요.", "chatIds": [%d]}
                                """
                                        .formatted(chat));
        runner.run();

        JsonNode replies = viewer.get("/api/broadcasts/" + id).data().at("/host/replies");
        assertThat(replies).hasSize(2);
        assertThat(replies.at("/0/body").asText()).isEqualTo("모자는 없어요. 대신 깃이 높아요.");
        assertThat(replies.at("/0/after").asLong()).isEqualTo(chat);
        assertThat(replies.at("/0/by").asText()).isEqualTo("HOST");
        assertThat(replies.at("/1/nicknames")).hasSize(2);
        assertThat(replies.at("/1/by").asText()).isEqualTo("MANAGER");
    }

    @Test
    @DisplayName("T-315-5 ai-engine이 꺼졌다 켜지면 남은 시간으로 다시 준비하고, 앞의 글에는 답하지 않는다")
    void preparesAgain() {
        open();
        jdbc.sql("UPDATE broadcasts SET started_at = now() - interval '30 minutes' WHERE id = :id")
                .param("id", id)
                .update();
        chat(fixtures.member(Role.BUYER), "아까 한 말");
        status = 404;
        runner.run();
        status = 200;
        runner.run();

        assertThat(prepared).hasSize(2);
        assertThat(prepared.getLast().path("minutes").asDouble()).isBetween(9.8, 10.0);
        assertThat(beats.getLast().path("seen").asLong()).isZero();
        assertThat(beats.getLast().path("events").findValuesAsText("type")).doesNotContain("chat");

        answer = "{\"state\": \"broken\", \"trouble\": \"voice\", \"news\": [], \"preload\": []}";
        runner.run();
        runner.run();
        assertThat(prepared).as("고장이면 쉬었다가 다시 준비시킨다").hasSize(2);
        assertThat(isLive()).isTrue();
    }

    @Test
    @DisplayName("T-315-6 진행자가 마지막 인사를 마치면 방송을 끝내고 잊는다")
    void endsAfterGoodbye() {
        open();
        answer =
                """
                {"state": "ended", "trouble": null, "preload": [], "news": [
                  {"seq": 1, "type": "line", "agoMs": 1100, "id": "1", "text": "안녕히 가세요.",
                   "sounds": [], "durationMs": 300, "faces": [], "energy": 1.0, "gesture": "bow",
                   "productId": null, "replyTo": null, "chatIds": []}]}
                """;
        runner.run();
        assertThat(isLive()).as("인사가 아직 들리는 중이다").isTrue();

        answer = QUIET.formatted("ended");
        LiveSocket.pause(500);
        runner.run();
        assertThat(isLive()).isFalse();
        runner.run();
        assertThat(sounds).containsExactly("DELETE");
        assertThat(viewer.get("/api/broadcasts/" + id).data().at("/host/line").isNull()).isTrue();
    }

    @Test
    @DisplayName("T-315-7 소리는 로그인하지 않아도 받고, 여럿이 한꺼번에 받아도 ai-engine에는 한 번 묻는다")
    void sharesSounds() {
        open();
        answer = answer.replace("[]}", "[\"" + KEY + "\"]}");
        runner.run();
        AiHostSounds shared = new AiHostSounds(engine, stage);

        List<CompletableFuture<byte[]>> all =
                IntStream.range(0, 8)
                        .mapToObj(i -> CompletableFuture.supplyAsync(() -> shared.get(id, KEY)))
                        .toList();
        all.forEach(each -> assertThat(each.join()).isEqualTo("mp3".getBytes()));
        assertThat(sounds).containsExactly("/host/sounds/" + KEY);

        String path = "/api/broadcasts/" + id + "/host-sounds/";
        assertThat(viewer.get(path + "..%2Fhealth").status()).isNotEqualTo(200);
        assertThat(viewer.get(path + "abc").status()).isEqualTo(404);
        long human = fixtures.liveBroadcast(Instant.now()).getId();
        assertThat(viewer.get("/api/broadcasts/" + human + "/host-sounds/" + KEY).status())
                .isEqualTo(404);
    }

    @Test
    @DisplayName("T-315-4 답하는 사이에 다른 말이 끼거나 끊겼다 다시 말해도 한 답은 한 번씩만 이어 적는다")
    void keepsOneReplyTogether() {
        open();
        long ask = chat(fixtures.member(Role.BUYER), "택배는 어디 거로 와요?");
        long small = chat(fixtures.member(Role.BUYER), "저 오늘 생일이에요");
        // ai-engine이 실제로 보낸 차례다(test_host_studio.py). 글을 읽어 주는 첫 문장에는 번호가 없다.
        answer =
                "{\"state\": \"live\", \"trouble\": null, \"preload\": [], \"news\": [%s]}"
                        .formatted(
                                String.join(
                                        ",",
                                        said(1, "택배는 어디 거로 와요? 지민님이 물어보셨네요."),
                                        said(2, "첫째, 택배 회사는 제가 몰라요.", ask),
                                        said(3, "생일 축하해요!", small),
                                        said(4, "둘째, 택배 도착은 주문 화면에 나와요.", ask),
                                        "{\"seq\": 5, \"type\": \"cut\", \"id\": \"4\", \"afterMs\": 300}",
                                        said(6, "앗, 잠시만요."),
                                        said(7, "둘째, 택배 도착은 주문 화면에 나와요.", ask),
                                        said(8, "셋째, 늦으면 고객센터로 전화 주세요.", ask)));
        runner.run();

        JsonNode replies = viewer.get("/api/broadcasts/" + id).data().at("/host/replies");
        assertThat(replies.findValuesAsText("body"))
                .containsExactlyInAnyOrder(
                        "첫째, 택배 회사는 제가 몰라요. 둘째, 택배 도착은 주문 화면에 나와요. 셋째, 늦으면 고객센터로 전화 주세요.",
                        "생일 축하해요!");
    }

    @Test
    @DisplayName("T-315-16 준비시킨 답을 못 받으면 아는지 먼저 묻고, 목소리를 여는 중이면 바로 다시 시킨다")
    void doesNotPrepareTwice() {
        startsAt(Duration.ofSeconds(-1));
        prepareStatus = 503;
        runner.run();
        prepareStatus = 202;
        prepareDelay = 2_500;
        runner.run();
        assertThat(prepared).as("503이면 쉬지 않고 다음 차례에 다시 시킨다").hasSize(2);

        prepareDelay = 0;
        runner.run();
        runner.run();
        assertThat(beats).isNotEmpty();
        assertThat(prepared).as("답만 늦은 것이라 또 시키지 않는다").hasSize(2);
    }

    @Test
    @DisplayName("T-315-17 보는 사람이 5분 동안 없으면 끝내고, 그 앞에는 끝내지 않는다")
    void endsWhenNobodyWatches() {
        open();
        Instant start = Instant.now();
        keepTalking();
        runner.run(start.plus(Duration.ofMinutes(4)));
        assertThat(isLive()).as("아직 5분이 안 됐다").isTrue();

        watchedAt(start.plus(Duration.ofMinutes(3)));
        keepTalking();
        runner.run(start.plus(Duration.ofMinutes(7)));
        assertThat(isLive()).as("4분 전까지 보던 사람이 있다").isTrue();
        int asked = beats.size();

        runner.run(start.plus(Duration.ofMinutes(8)).plusSeconds(1));
        assertThat(isLive()).isFalse();
        assertThat(beats).as("끝낸 방송의 일은 ai-engine에 알리지 않는다").hasSize(asked);
        runner.run(start.plus(Duration.ofMinutes(9)));
        assertThat(sounds).containsExactly("DELETE");
    }

    @Test
    @DisplayName("T-315-18 40분이 지난 방송은 다시 준비시키지 않고 끝낸다")
    void endsOldBroadcasts() {
        open();
        jdbc.sql("UPDATE broadcasts SET started_at = now() - interval '41 minutes' WHERE id = :id")
                .param("id", id)
                .update();
        runner.run();
        assertThat(isLive()).as("마지막 인사를 기다려 준다").isTrue();

        long human = fixtures.liveBroadcast(Instant.now().minus(Duration.ofHours(1))).getId();
        runner = newRunner(); // 서버가 다시 켜졌다
        runner.run();
        assertThat(isLive()).isFalse();
        assertThat(prepared).as("처음 한 번뿐이다").hasSize(1);
        assertThat(viewer.get("/api/broadcasts/" + human).data().path("status").asText())
                .as("사람이 하는 방송은 건드리지 않는다")
                .isEqualTo("LIVE");
    }

    @Test
    @DisplayName("T-315-27 시험 칸에서 일으킨 일은 진행자에게만 한 번 가고, 주문과 채팅과 값에는 남지 않는다")
    void sendsTestEvents() {
        open();
        long real = chat(fixtures.member(Role.BUYER), "모자 있어요?");
        runner.run();
        Instant now = Instant.now();
        tests.send(companyId, id, Kind.ORDER_RUSH, padding.id(), now);
        tests.send(companyId, id, Kind.JOIN_RUSH, null, now);
        AiTestEventService.Sent chats = tests.send(companyId, id, Kind.CHAT_RUSH, null, now);
        AiTestEventService.Sent off = tests.send(companyId, id, Kind.DISCOUNT, padding.id(), now);

        status = 503;
        runner.run();
        status = 200;
        runner.run();

        JsonNode events = beats.getLast().path("events");
        assertThat(events.findValuesAsText("type"))
                .as("못 받았으면 다시 알린다")
                .containsExactly(
                        "order", "order", "order", "order", "order", "join", "chat", "chat", "chat",
                        "chat", "chat", "price");
        assertThat(events.get(5).path("count").asInt()).isEqualTo(20);
        assertThat(chats.questions())
                .extracting(AiTestEventService.Question::text)
                .containsExactlyElementsOf(events.findValuesAsText("text"));
        assertThat(events.findValues("id"))
                .allMatch(each -> each.asLong() < 0)
                .doesNotHaveDuplicates();
        assertThat(off.price()).isEqualTo(103_200);
        assertThat(events.get(11).path("price").asInt()).isEqualTo(103_200);

        answer =
                "{\"state\": \"live\", \"trouble\": null, \"preload\": [], \"news\": [%s]}"
                        .formatted(said(1, "네, 빨아도 돼요.", events.get(6).path("id").asLong()));
        runner.run();
        assertThat(beats.getLast().path("events")).as("한 번만 알린다").isEmpty();
        JsonNode broadcast = viewer.get("/api/broadcasts/" + id).data();
        assertThat(broadcast.at("/host/replies/0/after").asLong()).isEqualTo(real);
        assertThat(broadcast.at("/products/0/price").asInt()).isEqualTo(129_000);
        assertThat(count("SELECT count(*) FROM chat_messages WHERE broadcast_id = :id"))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM order_items WHERE broadcast_id = :id")).isZero();

        tests.send(companyId, id, Kind.DISCOUNT_END, padding.id(), now);
        runner.run();
        assertThat(beats.getLast().at("/events/0/price").asInt()).isEqualTo(129_000);
    }

    @Test
    @DisplayName("T-315-28 시험은 켜 둔 서버에서, 방송하는 동안, 맡긴 기업만 하고, 같은 것은 쉬었다 누른다")
    void limitsTestEvents() {
        Instant now = Instant.now();
        assertThat(refused(tests, companyId, Kind.ORDER, padding.id(), now))
                .as("시작 전")
                .isEqualTo(ErrorCode.INVALID_STATE);
        open();
        long other = fixtures.member(Role.COMPANY);
        assertThat(refused(tests, other, Kind.ORDER, padding.id(), now))
                .as("다른 기업")
                .isEqualTo(ErrorCode.NOT_FOUND);
        long stranger = fixtures.product(companyId, 10_000, 1).id();
        assertThat(refused(tests, companyId, Kind.ORDER, stranger, now))
                .as("이 방송에 없는 상품")
                .isEqualTo(ErrorCode.NOT_FOUND);

        tests.send(companyId, id, Kind.ORDER, padding.id(), now);
        assertThat(refused(tests, companyId, Kind.ORDER, padding.id(), now.plusSeconds(4)))
                .as("바로 또 누름")
                .isEqualTo(ErrorCode.TOO_MANY_ATTEMPTS);
        tests.send(companyId, id, Kind.JOIN_RUSH, null, now);
        tests.send(companyId, id, Kind.ORDER, padding.id(), now.plusSeconds(5));

        for (boolean[] setting : new boolean[][] {{true, false}, {false, true}}) {
            AiTestEventService off =
                    new AiTestEventService(broadcasts, products, stage, setting[0], setting[1]);
            assertThat(off.isOn()).isFalse();
            assertThat(refused(off, companyId, Kind.ORDER, padding.id(), now))
                    .as("꺼 둔 서버")
                    .isEqualTo(ErrorCode.NOT_FOUND);
        }
        String path = "/api/ai-broadcasts/" + id + "/test-events";
        Map<String, Object> body = Map.of("kind", "JOIN_RUSH");
        assertThat(viewer.post(path, body).status()).isEqualTo(401);
        long buyer = fixtures.member(Role.BUYER);
        assertThat(Browser.as(port, buyer).post(path, body).status()).isEqualTo(403);
        Browser company = Browser.as(port, companyId);
        assertThat(company.post(path, body).status()).as("기본은 꺼져 있다").isEqualTo(404);
        assertThat(
                        company.get("/api/ai-broadcasts/availability")
                                .data()
                                .path("testing")
                                .asBoolean())
                .isFalse();
    }

    private ErrorCode refused(
            AiTestEventService service, long company, Kind kind, Long productId, Instant now) {
        try {
            service.send(company, id, kind, productId, now);
            return null;
        } catch (BusinessException e) {
            return e.errorCode();
        }
    }

    private int count(String sql) {
        return jdbc.sql(sql).param("id", id).query(Integer.class).single();
    }

    private AiHostRunner newRunner() {
        return new AiHostRunner(
                store, products, briefing, engine, hosts, stage, publisher, tests, clicks, models);
    }

    private void listen(InetSocketAddress address) throws IOException {
        server = HttpServer.create(address, 0);
        server.createContext("/host", this::reply);
        server.start();
    }

    private void reply(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        byte[] sent = exchange.getRequestBody().readAllBytes();
        byte[] body = new byte[0];
        int code = status;
        if (path.startsWith("/host/sounds/")) {
            sounds.add(path);
            LiveSocket.pause(200);
            body = "mp3".getBytes(StandardCharsets.UTF_8);
        } else if (exchange.getRequestMethod().equals("DELETE")) {
            sounds.add("DELETE");
            code = 204;
        } else if (path.endsWith("/beat")) {
            beats.add(json.readTree(sent));
            if (hangUp) {
                exchange.close();
                return;
            }
            body = code == 200 ? answer.getBytes(StandardCharsets.UTF_8) : body;
        } else {
            prepared.add(json.readTree(sent));
            LiveSocket.pause(prepareDelay);
            code = prepareStatus;
        }
        exchange.getResponseHeaders()
                .add(
                        "Content-Type",
                        path.startsWith("/host/sounds/") ? "audio/mpeg" : "application/json");
        exchange.sendResponseHeaders(code, body.length == 0 ? -1 : body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }

    /** 준비를 마치고 방송 중으로 만든다. */
    private void open() {
        startsAt(Duration.ofSeconds(-1));
        answer = QUIET.formatted("ready");
        runner.run();
        new AiBroadcastStarter(store, hosts, stage).startDue();
        answer = QUIET.formatted("live");
        runner.run();
        assertThat(isLive()).isTrue();
    }

    private boolean isLive() {
        return viewer.get("/api/broadcasts/" + id).data().path("status").asText().equals("LIVE");
    }

    private long approved(Duration fromNow) {
        long made =
                Browser.as(port, companyId)
                        .post(
                                UUID.randomUUID(),
                                "/api/ai-broadcasts",
                                Map.of(
                                        "title",
                                        "겨울 옷",
                                        "productIds",
                                        List.of(padding.id(), knit.id()),
                                        "startsAt",
                                        Instant.now().plus(Duration.ofHours(25)).toString()))
                        .data()
                        .path("id")
                        .asLong();
        jdbc.sql(
                        """
                        UPDATE ai_broadcasts SET approved_at = now(), answered_at = now(),
                          starts_at = :at, questions = '[]', script = CAST(:script AS jsonb)
                        WHERE broadcast_id = :id
                        """)
                .param("at", Timestamp.from(Instant.now().plus(fromNow)))
                .param("script", script())
                .param("id", made)
                .update();
        return made;
    }

    private String script() {
        String story =
                """
                {"id": "%s", "productId": null, "topic": "인사", "must": [], "facts": [], "when": [],
                 "examples": ["저는 AI예요."], "edited": false, "removed": %s, "event": %s}
                """;
        return """
        {"basic": false,
         "analysis": {"now": [], "plan": "싼 것부터", "order": [%d, %d], "worries": []},
         "stories": [%s, %s, %s]}
        """
                .formatted(
                        padding.id(),
                        knit.id(),
                        story.formatted("s1", "false", "null"),
                        story.formatted("s2", "true", "null"),
                        story.formatted("s4", "false", "\"LOW_STOCK\""));
    }

    private void startsAt(Duration fromNow) {
        jdbc.sql("UPDATE ai_broadcasts SET starts_at = :at WHERE broadcast_id = :id")
                .param("at", Timestamp.from(Instant.now().plus(fromNow)))
                .param("id", id)
                .update();
    }

    private long chat(long memberId, String body) {
        return jdbc.sql(
                        """
                        INSERT INTO chat_messages
                            (broadcast_id, member_id, client_id, body, sent_at, offset_ms)
                        VALUES (:id, :member, :client, :body, now(), 0) RETURNING id
                        """)
                .param("id", id)
                .param("member", memberId)
                .param("client", UUID.randomUUID())
                .param("body", body)
                .query(Long.class)
                .single();
    }

    private String said(int number, String text, long... chats) {
        String replyTo = chats.length == 0 ? "null" : "{\"nickname\": \"손님\", \"text\": \"글\"}";
        return """
        {"seq": %d, "type": "line", "agoMs": 0, "id": "%d", "text": "%s", "sounds": [],
         "durationMs": 1000, "faces": [], "energy": 1.0, "gesture": "nod",
         "productId": null, "replyTo": %s, "chatIds": %s}
        """
                .formatted(number, number, text, replyTo, Arrays.toString(chats));
    }

    /** 말이 없어서 끝나는 것과 섞이지 않게, 다음에 물으면 한마디 하게 한다. */
    private void keepTalking() {
        answer =
                "{\"state\": \"live\", \"trouble\": null, \"preload\": [], \"news\": [%s]}"
                        .formatted(said(1, "이건 무릎을 덮어요."));
    }

    private void watchedAt(Instant at) {
        jdbc.sql(
                        """
                        INSERT INTO viewing_intervals
                            (broadcast_id, visitor_id, playback_id, started_at, last_seen_at)
                        VALUES (:id, :visitor, :visitor, :at, :at)
                        """)
                .param("id", id)
                .param("visitor", UUID.randomUUID())
                .param("at", Timestamp.from(at))
                .update();
    }

    private void enter() {
        jdbc.sql(
                        """
                        INSERT INTO broadcast_events
                            (broadcast_id, type, occurred_at, offset_ms, visitor_id)
                        VALUES (:id, 'ENTERED', now(), 0, :visitor)
                        """)
                .param("id", id)
                .param("visitor", UUID.randomUUID())
                .update();
    }

    /** 마지막으로 알린 주문들의 상품. */
    private List<Long> soldNow() {
        return StreamSupport.stream(beats.getLast().path("events").spliterator(), false)
                .filter(event -> event.path("type").asText().equals("order"))
                .map(event -> event.path("productId").asLong())
                .toList();
    }

    /** 같은 상품의 다른 사이즈를 하나 더 만든다. */
    private long option(Product product) {
        return jdbc.sql(
                        """
                        INSERT INTO product_options (product_id, size, stock)
                        VALUES (:product, :size, 5) RETURNING id
                        """)
                .param("product", product.id())
                .param("size", UUID.randomUUID().toString().substring(0, 8))
                .query(Long.class)
                .single();
    }

    private void order(long buyer, Product product, String paid) {
        order(buyer, List.of(product.optionId()), product.price(), paid);
    }

    private void order(long buyer, List<Long> options, int total, String paid) {
        long order =
                jdbc.sql(
                                """
                                INSERT INTO orders (buyer_id, request_id, total_amount, ordered_at,
                                                    status, pay_until)
                                VALUES (:buyer, :request, :price, now(), :status, now())
                                RETURNING id
                                """)
                        .param("buyer", buyer)
                        .param("request", UUID.randomUUID())
                        .param("price", total)
                        .param("status", paid)
                        .query(Long.class)
                        .single();
        for (long option : options) {
            jdbc.sql(
                            """
                            INSERT INTO order_items (order_id, option_id, product_name, unit_price,
                                                     quantity, broadcast_id, offset_ms)
                            VALUES (:order, :option, '상품', 100, 1, :id, 0)
                            """)
                    .param("order", order)
                    .param("option", option)
                    .param("id", id)
                    .update();
        }
    }
}
