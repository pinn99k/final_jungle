package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.tcomuse.auth.CurrentMember;
import com.tcomuse.auth.Role;
import com.tcomuse.auth.TestAccounts;
import com.tcomuse.broadcast.AiTestEventService.Kind;
import com.tcomuse.broadcast.AiTrial.End;
import com.tcomuse.broadcast.AiTrial.Step;
import com.tcomuse.broadcast.AiTrialService.Blocked;
import com.tcomuse.broadcast.AiTrialService.Mine;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.realtime.RealtimePublisher;
import com.tcomuse.product.ProductCatalogQuery;
import com.tcomuse.product.ProductFaqStore;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import com.tcomuse.support.LiveSocket;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

/** 시험 시나리오. 진짜 ai-engine 대신, 정해 둔 답을 주는 서버로 본다. */
@IntegrationTest
class AiTrialTest {

    private static final String READY =
            "{\"missing\": [%s], \"spentUsd\": 1.25, \"limitUsd\": 3, \"fakeVoice\": false}";

    private static final String QUIET =
            "{\"state\": \"%s\", \"trouble\": null, \"news\": [], \"preload\": []}";

    private static final String LINE =
            """
            {"state": "live", "trouble": null, "preload": [], "news": [
              {"seq": 1, "type": "line", "agoMs": 200, "id": "a-1", "text": "안녕하세요.", "sounds": [],
               "durationMs": 1000, "faces": [], "energy": 1, "gesture": "greet", "productId": null,
               "replyTo": null, "chatIds": []}]}
            """;

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private ObjectMapper json;
    @Autowired private AiTrialStore trialStore;
    @Autowired private AiBroadcastStore store;
    @Autowired private BroadcastRepository broadcasts;
    @Autowired private BookingStore booking;
    @Autowired private BroadcastProductStore products;
    @Autowired private BroadcastEnder ender;
    @Autowired private BroadcastHostService hosts;
    @Autowired private AiHostStage stage;
    @Autowired private AiHostBriefing briefing;
    @Autowired private AiTrialStock stock;
    @Autowired private AiTrialGate gate;
    @Autowired private TestAccounts accounts;
    @Autowired private TransactionTemplate transaction;
    @Autowired private RealtimePublisher publisher;
    @Autowired private ProductCatalogQuery catalog;
    @Autowired private ProductFaqStore faqs;
    @Autowired private AiTrendQuery trends;

    private final List<String> called = new CopyOnWriteArrayList<>();
    private final List<JsonNode> beats = new CopyOnWriteArrayList<>();
    private volatile JsonNode prepared;
    private volatile String missing = "";
    private volatile String pulse = QUIET.formatted("ready");
    private volatile int scriptStatus = 200;
    private volatile Runnable whileWriting = () -> {};

    private HttpServer server;
    private AiTrialService trials;
    private AiScriptWorker worker;
    private AiHostRunner runner;
    private AiBroadcastStarter starter;
    private CurrentMember me;
    private Browser mine;
    private Product padding;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::reply);
        server.start();
        String url = "http://127.0.0.1:" + server.getAddress().getPort();
        AiHostEngine engine = new AiHostEngine(url);
        AiWriter writer = new AiWriter(url);
        // 시험하는 서버는 맡기기를 켜지 않은 서버다. 시험 방송만 돌아야 한다.
        AiTestEventService tests =
                new AiTestEventService(broadcasts, products, stage, false, false);
        trials = service(engine, writer, tests, true);
        worker =
                new AiScriptWorker(
                        store, broadcasts, products, catalog, faqs, trends, writer, trials);
        runner =
                new AiHostRunner(
                        store, products, briefing, engine, hosts, stage, publisher, tests, trials,
                        stock, false);
        starter = new AiBroadcastStarter(store, hosts, stage, false);

        jdbc.sql(
                        """
                        UPDATE ai_trials SET ended_at = now(), end_reason = 'DONE'
                        WHERE ended_at IS NULL
                        """)
                .update();
        jdbc.sql(
                        """
                        UPDATE broadcasts SET status = 'ENDED', started_at = COALESCE(started_at, now()),
                            ended_at = now(), end_reason = 'HOST'
                        WHERE trial AND status <> 'ENDED'
                        """)
                .update();
        jdbc.sql("UPDATE ai_broadcasts SET next_try_at = now() + interval '1 day'").update();

        // 미리 만든 시험용 기업의 이메일을 쓰는 기업
        jdbc.sql(
                        """
                        UPDATE members SET email = 'old-' || id || '@tcomuse.test'
                        WHERE email = 'company01@tcomuse.test'
                        """)
                .update();
        long id = fixtures.member(Role.COMPANY);
        jdbc.sql("UPDATE members SET email = 'company01@tcomuse.test' WHERE id = :id")
                .param("id", id)
                .update();
        me = new CurrentMember(id, "company01@tcomuse.test", Role.COMPANY);
        mine = Browser.login(port, me.email(), Browser.PASSWORD);
        padding = fixtures.product(id, 129_000, 10);
    }

    @AfterEach
    void stop() {
        server.stop(0);
        gate.remember(Optional.empty());
    }

    @Test
    @DisplayName("T-315-32 한 번 누르면 AI가 대본을 쓰고, 승인을 기다리지 않고 바로 켜서 5분 뒤에 끝낸다")
    void runsFromScriptToEnd() {
        press();
        assertThat(now().step()).isEqualTo(Step.WRITING);
        write();
        assertThat(called).as("기업에게 물을 것을 만들지 않는다").doesNotContain("POST /scripts/questions");
        assertThat(now().step()).isEqualTo(Step.VOICING);
        runner.run();
        starter.startDue();
        assertThat(prepared.path("minutes").asDouble()).isEqualTo(5);
        assertThat(prepared.path("strict").asBoolean()).as("예시로 갈아타지 않는다").isTrue();
        assertThat(now().step()).isEqualTo(Step.LIVE);

        Instant before = Instant.now();
        pulse = LINE;
        runner.run();
        assertThat(beats.getLast().path("open").asBoolean()).isTrue();
        Instant heard = trialStore.findOpen().orElseThrow().firstSoundAt();
        assertThat(heard).as("첫 소리가 나는 때").isAfter(before);
        assertThat(now().leftMs()).isBetween(295_000L, 300_000L);

        trials.keep(heard.plus(Duration.ofMinutes(5)).minusMillis(1));
        assertThat(now().step()).isEqualTo(Step.LIVE);
        trials.keep(heard.plus(Duration.ofMinutes(5)));
        assertThat(now().step()).isEqualTo(Step.ENDED);
        assertThat(now().endReason()).isEqualTo(End.DONE);
        assertThat(status(now().broadcastId())).isEqualTo("ENDED");

        int asked = called.size();
        runner.run();
        assertThat(called).as("끝나면 진행자를 멈춘다").hasSize(asked + 1);
        assertThat(called.getLast()).startsWith("DELETE /host/");
        runner.run();
        worker.workOnce();
        assertThat(called).as("그 뒤로는 AI를 부르지 않는다").hasSize(asked + 1);
    }

    @Test
    @DisplayName("T-315-32 진행자가 마지막 인사를 마치면 5분 전이라도 끝난다")
    void endsAfterGoodbye() {
        long id = live();
        pulse = QUIET.formatted("ended");
        runner.run();
        assertThat(now().endReason()).isEqualTo(End.DONE);
        assertThat(status(id)).isEqualTo("ENDED");
    }

    @Test
    @DisplayName("T-315-32 소리가 한 번도 나지 않아도, 화면을 닫아도 켠 때부터 5분이면 끝난다")
    void endsWithoutSound() {
        long id = live();
        Instant startedAt = trialStore.findOpen().orElseThrow().liveAt();
        trials.keep(startedAt.plus(Duration.ofMinutes(5)));
        assertThat(status(id)).isEqualTo("ENDED");
    }

    @Test
    @DisplayName("T-315-32 8분이 지나도 켜지지 않으면 그만둔다")
    void givesUpWaiting() {
        press();
        Instant pressedAt = trialStore.findOpen().orElseThrow().createdAt();
        trials.keep(pressedAt.plus(Duration.ofMinutes(8)).minusMillis(1));
        assertThat(now().step()).isEqualTo(Step.WRITING);
        trials.keep(pressedAt.plus(Duration.ofMinutes(8)));
        assertThat(now().endReason()).isEqualTo(End.LATE);
    }

    @Test
    @DisplayName("T-315-32 운영자가 방송을 먼저 끝냈으면 시험도 끝난다")
    void followsTheBroadcast() {
        long id = live();
        hosts.end(id, me.id());
        trials.keep(Instant.now());
        assertThat(now().step()).isEqualTo(Step.ENDED);
    }

    @Test
    @DisplayName("T-315-33 켤 수 없으면 까닭을 말하고, 눌러도 AI를 부르지 않는다")
    void saysWhyItCannotStart() {
        for (Blocked each :
                List.of(
                        Blocked.WRITER,
                        Blocked.KEY,
                        Blocked.MODEL,
                        Blocked.CAP,
                        Blocked.VOICE,
                        Blocked.MONEY)) {
            missing = "\"%s\"".formatted(each.name().toLowerCase());
            assertThat(trials.view(me).blocked()).isEqualTo(each);
            assertThat(refused(this::press)).isEqualTo(ErrorCode.INVALID_STATE);
        }
        missing = "";
        AiTrialService.View view = trials.view(me);
        assertThat(view.blocked()).isNull();
        assertThat(view.spentUsd()).isEqualTo(1.25);
        assertThat(view.limitUsd()).isEqualTo(3);
        assertThat(view.products())
                .extracting(AiTrialStore.Choice::id)
                .containsExactly(padding.id());

        AiTrialService off =
                service(new AiHostEngine("http://127.0.0.1:1"), new AiWriter(""), null, false);
        assertThat(off.view(me).blocked()).isEqualTo(Blocked.OFF);
        assertThat(refused(() -> off.start(me, List.of(padding.id()))))
                .isEqualTo(ErrorCode.INVALID_STATE);
        AiTrialService alone =
                service(new AiHostEngine("http://127.0.0.1:1"), new AiWriter(""), null, true);
        assertThat(alone.view(me).blocked()).isEqualTo(Blocked.ENGINE);

        fixtures.changePrice(padding, 1_000);
        jdbc.sql("UPDATE product_options SET stock = 0 WHERE id = :id")
                .param("id", padding.optionId())
                .update();
        assertThat(trials.view(me).blocked()).as("팔 것이 없다").isEqualTo(Blocked.PRODUCT);
        assertThat(called).as("묻기만 했다").containsOnly("GET /trial");
    }

    @Test
    @DisplayName("T-315-34 대본을 쓰는 동안 멈추면 쓰던 것을 그만두고, 늦게 온 대본도 쓰지 않는다")
    void stopsWhileWriting() {
        press();
        long id = now().broadcastId();
        worker.workOnce();
        whileWriting = () -> trials.stop(me, now().id());
        worker.workOnce();

        assertThat(now().endReason()).isEqualTo(End.STOPPED);
        assertThat(called).anyMatch(each -> each.startsWith("DELETE /scripts?job=" + id + "-"));
        assertThat(broadcasts.findById(id)).isEmpty();
        int asked = called.size();
        worker.workOnce();
        runner.run();
        starter.startDue();
        assertThat(called).as("멈춘 뒤에는 AI를 부르지 않는다").hasSize(asked);
        trials.stop(me, now().id());
        assertThat(now().endReason()).as("두 번 눌러도 같다").isEqualTo(End.STOPPED);
    }

    @Test
    @DisplayName("T-315-34 방송 중에 멈추면 바로 끝난다")
    void stopsWhileLive() {
        long id = live();
        trials.stop(me, now().id());
        assertThat(status(id)).isEqualTo("ENDED");
        assertThat(now().endReason()).isEqualTo(End.STOPPED);
        runner.run();
        assertThat(called.getLast()).isEqualTo("DELETE /host/" + id);
    }

    @Test
    @DisplayName("T-315-35 AI가 대본을 쓰지 못하면 기본 대본으로 대신하지 않고 끝낸다")
    void doesNotUseBasicScript() {
        for (int failure : new int[] {502, 503}) {
            scriptStatus = failure;
            called.clear();
            press();
            long id = now().broadcastId();
            worker.workOnce();
            worker.workOnce();
            worker.workOnce();
            assertThat(now().endReason()).isEqualTo(End.SCRIPT);
            assertThat(called.stream().filter(each -> each.startsWith("POST /scripts")))
                    .as("돈을 들여 저절로 다시 시키지 않는다")
                    .hasSize(1);
            assertThat(broadcasts.findById(id)).isEmpty();
        }
        press();
        worker.workOnce();
        missing = "\"money\"";
        worker.workOnce();
        assertThat(now().endReason()).as("돈이 모자라서였다").isEqualTo(End.MONEY);
    }

    @Test
    @DisplayName("T-315-35 진행자가 멈추면 다시 준비시키지 않고 끝낸다")
    void endsWhenHostBreaks() {
        long id = live();
        pulse = QUIET.formatted("broken");
        runner.run();
        assertThat(now().endReason()).isEqualTo(End.HOST);
        assertThat(status(id)).isEqualTo("ENDED");
    }

    @Test
    @DisplayName("T-315-36 운영자와 시험용 기업만 쓴다")
    void onlyTestersCanUseIt() {
        String path = "/api/ai-trials";
        Map<String, Object> body = Map.of("productIds", List.of(padding.id()));
        Map<String, Object> event = Map.of("kind", "JOIN_RUSH");
        assertThat(Browser.visit(port).get(path).status()).isEqualTo(401);
        for (Role role : List.of(Role.BUYER, Role.SHOWHOST, Role.COMPANY)) {
            Browser other = Browser.as(port, fixtures.member(role));
            assertThat(other.get(path).status()).as(role.name()).isEqualTo(403);
            assertThat(other.post(path, body).status()).as(role.name()).isEqualTo(403);
            assertThat(other.delete(path + "/1").status()).as(role.name()).isEqualTo(403);
            assertThat(other.post(path + "/1/events", event).status()).isEqualTo(403);
            assertThat(other.post(path + "/1/stocks", Map.of("stocks", List.of())).status())
                    .isEqualTo(403);
        }
        Browser admin = Browser.as(port, fixtures.member(Role.ADMIN));
        for (Browser tester : List.of(mine, admin)) {
            assertThat(tester.get(path).data().path("blocked").asText())
                    .as("기본은 꺼져 있다")
                    .isEqualTo("OFF");
            assertThat(tester.post(path, body).status()).isEqualTo(409);
        }
        String availability = "/api/ai-broadcasts/availability";
        assertThat(mine.get(availability).data().path("trial").asBoolean()).isTrue();
        Browser company = Browser.as(port, fixtures.member(Role.COMPANY));
        assertThat(company.get(availability).data().path("trial").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("T-315-36 시험은 켠 사람에게만 보이고, 남의 시험은 멈추거나 건드리지 못한다")
    void onlyTheStarterSeesIt() {
        long id = live();
        String path = "/api/broadcasts/" + id;
        assertThat(mine.get(path).data().path("trial").asBoolean()).isTrue();
        assertThat(mine.get(path + "/chats").status()).isEqualTo(200);
        Browser buyer = Browser.as(port, fixtures.member(Role.BUYER));
        long adminId = fixtures.member(Role.ADMIN);
        for (Browser other : List.of(Browser.visit(port), buyer, Browser.as(port, adminId))) {
            assertThat(other.get(path).status()).isEqualTo(404);
            assertThat(other.get(path + "/chats").status()).isEqualTo(404);
            assertThat(other.get(path + "/like").status()).isEqualTo(404);
            assertThat(other.getHtml(path + "/share").statusCode()).isEqualTo(404);
        }
        assertThat(mine.getHtml(path + "/share").statusCode()).isEqualTo(404);
        LiveSocket stranger = buyer.connect();
        stranger.listen("/sub/broadcasts/" + id);
        assertThat(stranger.rejection.orTimeout(5, TimeUnit.SECONDS).join()).contains("FORBIDDEN");

        CurrentMember admin = new CurrentMember(adminId, "a@a.test", Role.ADMIN);
        AiTrialService.View view = trials.view(admin);
        assertThat(view.trial()).isNull();
        assertThat(view.busyMinutes()).isEqualTo(5);
        long trial = now().id();
        assertThat(refused(() -> trials.stop(admin, trial))).isEqualTo(ErrorCode.NOT_FOUND);
        assertThat(refused(() -> trials.send(admin, trial, Kind.JOIN_RUSH, null, Instant.now())))
                .isEqualTo(ErrorCode.NOT_FOUND);
        assertThat(refused(() -> trials.change(admin, trial, List.of())))
                .isEqualTo(ErrorCode.NOT_FOUND);
        assertThat(status(id)).isEqualTo("LIVE");
    }

    @Test
    @DisplayName("T-315-36 손님의 목록과 기업의 목록, 리포트에 나오지 않는다")
    void staysOutOfListsAndReports() {
        long id = live();
        Browser guest = Browser.visit(port);
        assertThat(guest.get("/api/broadcasts").data().findValuesAsText("id"))
                .doesNotContain(String.valueOf(id));
        JsonNode product = guest.get("/api/products/" + padding.id()).data();
        assertThat(product.toString()).doesNotContain("\"broadcasts\":[{");
        assertThat(guest.get("/api/profiles/" + me.id()).data().path("broadcasts").size()).isZero();
        assertThat(guest.get("/api/products?size=50").data().toString())
                .doesNotContain("\"broadcastId\":" + id);
        assertThat(mine.get("/api/broadcasts/mine").data().findValuesAsText("id"))
                .doesNotContain(String.valueOf(id));
        for (String path : List.of("/api/ai-broadcasts/" + id)) {
            assertThat(mine.get(path).status()).isEqualTo(404);
            assertThat(mine.delete(path).status()).isEqualTo(404);
        }

        trials.stop(me, now().id());
        assertThat(mine.get("/api/broadcasts/" + id + "/report").status()).isEqualTo(404);
        Browser admin = Browser.as(port, fixtures.member(Role.ADMIN));
        assertThat(admin.get("/api/broadcasts/" + id + "/report").status()).isEqualTo(404);
        assertThat(admin.get("/api/admin/broadcasts/ended").data().toString())
                .doesNotContain("\"id\":" + id + ",");
        assertThat(mine.get("/api/broadcasts/comparison").data().path("products").size()).isZero();
        assertThat(
                        mine.patch(
                                        UUID.randomUUID(),
                                        "/api/products/mine/" + padding.id(),
                                        Map.of("price", Map.of("from", 129_000, "to", 99_000)))
                                .status())
                .as("시험이 끝난 뒤 5분 동안에도 가격을 바꿀 수 있다")
                .isEqualTo(200);
    }

    @Test
    @DisplayName("T-315-36 시험 방송에서는 살 수 없다")
    void nobodyBuysThere() {
        long id = live();
        Browser buyer = Browser.as(port, fixtures.member(Role.BUYER));
        var answer =
                buyer.order(
                        UUID.randomUUID(),
                        Map.of(
                                "broadcastId",
                                id,
                                "items",
                                List.of(
                                        Map.of(
                                                "optionId",
                                                padding.optionId(),
                                                "quantity",
                                                1,
                                                "price",
                                                129_000))));
        assertThat(answer.status()).isGreaterThanOrEqualTo(400);
        assertThat(fixtures.stock(padding)).isEqualTo(10);
    }

    @Test
    @DisplayName("T-315-37 여럿이 한꺼번에 눌러도 시험은 하나만 켜진다")
    void oneAtATime() {
        List<CompletableFuture<ErrorCode>> presses =
                IntStream.range(0, 6)
                        .mapToObj(i -> CompletableFuture.supplyAsync(() -> refused(this::press)))
                        .toList();
        List<ErrorCode> answers = presses.stream().map(CompletableFuture::join).toList();
        assertThat(answers).filteredOn(Objects::isNull).hasSize(1);
        assertThat(answers).filteredOn(Objects::nonNull).containsOnly(ErrorCode.INVALID_STATE);
        assertThat(
                        jdbc.sql("SELECT count(*) FROM broadcasts WHERE company_id = :id")
                                .param("id", me.id())
                                .query(Integer.class)
                                .single())
                .as("거절된 것은 방송도 남기지 않는다")
                .isEqualTo(1);
        trials.stop(me, now().id());
        press();
        assertThat(now().step()).isEqualTo(Step.WRITING);
    }

    @Test
    @DisplayName("T-315-38 재고 버튼은 이 방송 안에서만 바뀌고 진짜 재고는 그대로다")
    void stockStaysInsideTheTrial() {
        long id = live();
        runner.run();
        BlockingQueue<JsonNode> news = mine.connect().listenBroadcast(id);
        long trial = now().id();
        trials.change(me, trial, List.of(new AiTrialStock.Stock(padding.optionId(), 0)));

        assertThat(LiveSocket.next(news).at("/data/stocks/0/stock").asInt(-1)).isZero();
        assertThat(shownStock(id)).isZero();
        runner.run();
        JsonNode told = beats.getLast().at("/events/0");
        assertThat(told.path("type").asText()).isEqualTo("stock");
        assertThat(told.at("/options/0/stock").asInt(-1)).isZero();
        assertThat(fixtures.stock(padding)).as("가게에서는 그대로 팔린다").isEqualTo(10);

        for (long option : new long[] {padding.optionId(), fixtures.product(1_000, 5).optionId()}) {
            assertThat(
                            refused(() ->
                                    trials.change(
                                            me,
                                            trial,
                                            List.of(new AiTrialStock.Stock(option, 11)))))
                    .as("진짜보다 많거나 이 방송에 없는 것")
                    .isEqualTo(ErrorCode.VALIDATION_ERROR);
        }
        jdbc.sql("UPDATE product_options SET stock = 7 WHERE id = :id")
                .param("id", padding.optionId())
                .update();
        trials.change(me, trial, List.of());
        assertThat(shownStock(id)).as("그사이 가게에서 팔린 것은 빠진다").isEqualTo(7);
        trials.stop(me, trial);
        assertThat(fixtures.stock(padding)).isEqualTo(7);
    }

    @Test
    @DisplayName("T-315-38 일으킨 일과 채팅을 진행자가 듣는다")
    void hearsEventsAndChats() {
        long id = live();
        runner.run();
        trials.send(me, now().id(), Kind.ORDER_RUSH, padding.id(), Instant.now());
        mine.connect()
                .send(
                        "/pub/broadcasts/" + id + "/chat",
                        Map.of("clientId", UUID.randomUUID().toString(), "body", "이거 따뜻해요?"));
        for (int i = 0; i < 50 && store.findLastChatId(id) == 0; i++) {
            LiveSocket.pause(100);
        }
        runner.run();
        List<String> types = beats.getLast().path("events").findValuesAsText("type");
        assertThat(types).contains("chat");
        assertThat(types.stream().filter("order"::equals)).hasSize(5);
    }

    private AiTrialService service(
            AiHostEngine engine, AiWriter writer, AiTestEventService tests, boolean on) {
        return new AiTrialService(
                trialStore,
                store,
                broadcasts,
                booking,
                products,
                ender,
                engine,
                writer,
                tests,
                stock,
                gate,
                accounts,
                transaction,
                on);
    }

    private void press() {
        trials.start(me, List.of(padding.id()));
    }

    /** 첫 차례에는 전에 적은 답을 모으고, 다음 차례에 대본을 쓴다. */
    private void write() {
        worker.workOnce();
        worker.workOnce();
    }

    private long live() {
        press();
        write();
        runner.run();
        starter.startDue();
        pulse = QUIET.formatted("live");
        assertThat(now().step()).isEqualTo(Step.LIVE);
        return now().broadcastId();
    }

    private Mine now() {
        return trials.view(me).trial();
    }

    private String status(long id) {
        return broadcasts.findById(id).orElseThrow().getStatus().name();
    }

    private int shownStock(long id) {
        return mine.get("/api/broadcasts/" + id).data().at("/products/0/options/0/stock").asInt(-1);
    }

    private static ErrorCode refused(Runnable work) {
        try {
            work.run();
            return null;
        } catch (BusinessException e) {
            return e.errorCode();
        }
    }

    private void reply(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().toString();
        String method = exchange.getRequestMethod();
        byte[] sent = exchange.getRequestBody().readAllBytes();
        called.add(method + " " + path);
        int code = 200;
        String body = "";
        if (method.equals("DELETE")) {
            code = 204;
        } else if (path.equals("/trial")) {
            body = READY.formatted(missing);
        } else if (path.startsWith("/scripts")) {
            whileWriting.run();
            code = scriptStatus;
            body = code == 200 ? script(json.readTree(sent)) : "";
        } else if (path.endsWith("/beat")) {
            beats.add(json.readTree(sent));
            body = pulse;
        } else {
            prepared = json.readTree(sent);
            code = 202;
        }
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(code, bytes.length == 0 ? -1 : bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private static String script(JsonNode material) {
        long id = material.at("/products/0/id").asLong();
        return """
        {"plan": "하나씩", "order": [%d], "worries": [], "events": [], "stories": [
          {"productId": null, "topic": "인사", "must": ["ai"], "facts": [], "when": ["방송을 켰을 때"],
           "examples": ["저는 AI 진행자예요."]},
          {"productId": %d, "topic": "가격", "must": ["price"], "facts": ["p%d.price"],
           "when": ["처음 꺼낼 때"], "examples": ["이건 {가격}이에요."]}]}
        """
                .formatted(id, id, id);
    }
}
