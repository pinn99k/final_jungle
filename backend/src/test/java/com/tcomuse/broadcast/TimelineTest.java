package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.tcomuse.auth.Role;
import com.tcomuse.broadcast.VideoChannels.Channel;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@IntegrationTest
@TestPropertySource(
        properties = {
            "app.timeline.enabled=true",
            "app.speech.enabled=true",
            "app.ai-engine.url=http://localhost:1",
            "app.timeline.token=${random.uuid}"
        })
class TimelineTest {
    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private BroadcastEventStore events;
    @Autowired private BroadcastVideoStore videos;
    @Autowired private ObjectMapper json;

    @Autowired
    @Qualifier("timelineScheduler")
    TaskScheduler scheduler;

    @MockitoBean Recordings recordings;

    private Instant startedAt;
    private Broadcast broadcast;
    private Product knit;
    private Product padding;
    private Product coat;

    @BeforeEach
    void prepare() {
        knit = fixtures.product(39000, 5);
        padding = fixtures.product(knit.companyId(), 90000, 5);
        coat = fixtures.product(knit.companyId(), 120000, 5);
        startedAt = Instant.now().minusSeconds(1200).truncatedTo(ChronoUnit.MILLIS);
        broadcast = fixtures.liveBroadcast(startedAt, knit, padding, coat);
        show(knit, 10);
        videos.add(
                broadcast.getId(),
                new Channel(
                        "channel-" + broadcast.getId(),
                        "key-" + broadcast.getId(),
                        "in",
                        "https://live.test"));
    }

    private void show(Product product, int seconds) {
        events.productChanged(broadcast, product.id(), startedAt.plusSeconds(seconds));
    }

    @MockitoBean TimelineWorker worker;
    @MockitoBean TimelineVault vault;
    @Autowired TimelineKeys keys;
    @Autowired TimelineJobs jobs;
    @Autowired TimelineService timelines;
    @Autowired TimelineCaptions captions;
    @Autowired BroadcastRepository broadcasts;
    @Autowired JdbcClient jdbc;
    @Autowired BroadcastProductStore products;

    private long enable() {
        long id = broadcast.getId();
        keys.replace(UUID.randomUUID().toString());
        timelines.configure(id, broadcast.getHostId(), true, true);
        jdbc.sql("UPDATE timeline_settings SET changed_at=:at WHERE broadcast_id=:id")
                .param("at", java.sql.Timestamp.from(startedAt))
                .param("id", id)
                .update();
        return id;
    }

    @Test
    @DisplayName("T-373-17 상품 설명은 통과시키고 띄어 쓴 이름은 가리며 나눠 말한 연락처는 구간째 뺀다")
    void maskSpeech() {
        for (String words :
                List.of(
                        "지금 구매하시면 구성품도 두 개예요",
                        "다시 보여드릴게요 지금 구매하시면 돼요",
                        "보시면 이 제품은 방수 기능도 있습니다 구매 혜택도 있고요",
                        "보시면 주머니에도 들어가고 구김이 없어요")) {
            assertThat(TimelineCaptions.masked(words)).isEqualTo(words);
        }
        assertThat(TimelineCaptions.masked("구매자 님, 사이즈는 같아요")).isEqualTo("[이름], 사이즈는 같아요");
        for (String words :
                List.of("서울 특별시 예시구 가상동", "부산시 가상구", "받는 분의 주 소", "공 일 공", "０１・０", "예시로 42길")) {
            assertThat(TimelineCaptions.masked(words)).isNull();
        }
        long id = enable();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(32), "두께는 얇아요");
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(33), "일이삼사");
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(36), "오육칠팔");
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(38), "같은 구간에 늦게 온 줄이에요");
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(46), "다음 구간은 안전해요");
        assertThat(jobs.reserve(id).input().lines()).containsExactly("다음 구간은 안전해요");
    }

    @Test
    @DisplayName("T-373-17 여러 줄을 이어야 가릴 수 있는 이름은 해당 구간을 분석과 운영자 조회에서 뺀다")
    void splitName() {
        long id = enable();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(31), "두께는 얇아요");
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(32), "구매자");
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(33), "님, 사이즈는 같아요");
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(34), "이 줄도 제외해요");
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(45), "구매자님 소재는 면이에요");
        String expected = "[이름] 소재는 면이에요";
        var seen = timelines.captions(id, fixtures.member(Role.ADMIN), "RECOVERY");
        var job = jobs.reserve(id);
        org.junit.jupiter.api.Assertions.assertAll(
                () ->
                        assertThat(seen)
                                .containsExactly(new TimelineService.Caption(45000, expected)),
                () -> assertThat(job.input().lines()).containsExactly(expected));
    }

    @Test
    @DisplayName("T-373-17 서로 다른 구간을 분석 직전에 이어서 추가 마스킹이 필요하면 전송하지 않는다")
    void checkBeforeSending() {
        long id = enable();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(14), "구매자");
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(45), "님, 사이즈는 같아요");
        assertThat(jobs.reserve(id)).isNull();
        assertThat(jobs.pending()).doesNotContain(id);
    }

    @Test
    @DisplayName("T-373-17 15초 경계 양쪽에 나뉜 이름은 도착 순서가 뒤집혀도 두 구간에서 제외한다")
    void splitAtBoundary() {
        long id = enable();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(45), "님, 사이즈는 같아요");
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(44), "구매자");
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(48), "늦은 줄이에요");
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(60), "다음 구간이에요");
        assertThat(timelines.captions(id, fixtures.member(Role.ADMIN), "RECOVERY"))
                .containsExactly(new TimelineService.Caption(60000, "다음 구간이에요"));
        assertThat(jobs.reserve(id).input().lines()).containsExactly("다음 구간이에요");
    }

    @Test
    @DisplayName("T-420-2 분석 도중 비공개로 바꿔도 운영자는 완성된 목차를 보고 재공개하면 시청자도 본다")
    void hiddenDuringAnalysis() {
        long id = enable();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(12), "소재는 면이에요");
        broadcast.end(EndReason.HOST, Instant.now());
        broadcasts.save(broadcast);
        when(recordings.findAll("channel-" + id))
                .thenReturn(
                        List.of(
                                new Recordings.Recording(
                                        startedAt,
                                        URI.create("https://cdn.test/entry.m3u8"),
                                        "#EXTM3U\n" + "#EXTINF:2.0,\nchunk.ts\n".repeat(10))));
        var admin = Browser.as(port, fixtures.member(Role.ADMIN));
        var guest = Browser.visit(port);
        String change = "/api/admin/broadcasts/" + id + "/replay-visibility";
        String timeline = "/api/broadcasts/" + id + "/timeline";
        var job = jobs.reserve(id);
        assertThat(job).isNotNull();
        assertThat(admin.put(change, Map.of("visibility", "PRIVATE")).status()).isEqualTo(200);
        jobs.finish(
                job,
                new TimelineAnalyzer.Result(
                        List.of(new TimelineAnalyzer.Hit(1, 1, 7)), 0, 0, 500, 30));

        assertThat(guest.get(timeline).data().path("marks")).isEmpty();
        assertThat(admin.get(timeline).data().findValuesAsText("topic")).contains("소재·성분");
        assertThat(admin.put(change, Map.of("visibility", "PUBLIC")).status()).isEqualTo(200);
        assertThat(guest.get(timeline).data().findValuesAsText("topic")).contains("소재·성분");
        assertThat(jobs.pending()).doesNotContain(id);
    }

    @Test
    @DisplayName("T-420-2 비공개 중에는 새 분석을 보류하고 재공개하면 재개하되 삭제 뒤 도착한 결과는 버린다")
    void pauseAnalysisWhileHidden() {
        long id = enable();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(12), "소재는 면이에요");
        broadcast.end(EndReason.TIME_LIMIT, Instant.now());
        broadcasts.save(broadcast);
        var admin = Browser.as(port, fixtures.member(Role.ADMIN));
        String change = "/api/admin/broadcasts/" + id + "/replay-visibility";
        assertThat(admin.put(change, Map.of("visibility", "PRIVATE")).status()).isEqualTo(200);
        assertThat(jobs.pending()).doesNotContain(id);
        assertThat(jobs.reserve(id)).isNull();
        assertThat(admin.put(change, Map.of("visibility", "PUBLIC")).status()).isEqualTo(200);
        assertThat(jobs.pending()).contains(id);
        var job = jobs.reserve(id);
        assertThat(job).isNotNull();
        assertThat(admin.delete("/api/broadcasts/" + id + "/replay").status()).isEqualTo(200);
        jobs.finish(
                job,
                new TimelineAnalyzer.Result(
                        List.of(new TimelineAnalyzer.Hit(1, 1, 7)), 0, 0, 500, 30));
        assertThat(timelines.hasMark(id, knit.id(), 12000)).isFalse();
    }

    @Test
    @DisplayName("T-391-2 다시보기를 내린 방송은 미처리 자막이 남아도 분석 대기 목록에서 빠진다")
    void deletedReplayNotPending() {
        long id = enable();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(12), "소재는 면이에요");
        broadcast.end(EndReason.HOST, Instant.now());
        broadcasts.save(broadcast);
        assertThat(jobs.pending()).contains(id);
        var host = Browser.as(port, broadcast.getHostId());
        assertThat(host.delete("/api/broadcasts/" + id + "/replay").status()).isEqualTo(200);
        assertThat(jobs.pending()).doesNotContain(id);
        assertThat(jobs.reserve(id)).isNull();
        assertThat(timelines.captions(id, fixtures.member(Role.ADMIN), "RECOVERY")).hasSize(1);
    }

    @Test
    @DisplayName("T-373-7 키 관리는 운영자만, 자막은 사유와 조회 이력을 남기고 기한 안에서만 본다")
    void adminOnly() {
        long id = enable();
        String path = "/api/admin/timeline/key";
        String lines = "/api/admin/timeline/" + id + "/captions";
        Browser admin = Browser.as(port, fixtures.member(Role.ADMIN));
        Browser host = Browser.as(port, broadcast.getHostId());
        String value = UUID.randomUUID().toString();
        assertThat(host.get(path).status()).isEqualTo(403);
        assertThat(host.post(path, Map.of("value", value)).status()).isEqualTo(403);
        assertThat(host.delete(path).status()).isEqualTo(403);
        assertThat(host.post(lines, Map.of("reason", "REPORT")).status()).isEqualTo(403);
        assertThat(admin.post(path, Map.of("value", value)).status()).isEqualTo(200);
        assertThat(admin.get(path).data().toString()).isEqualTo("true");
        assertThat(admin.post(lines, Map.of("reason", "")).status()).isEqualTo(400);
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(10), "연락처가 필요해요");
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(12), "같은 구간의 줄");
        var line = UUID.randomUUID();
        captions.accept(id, line, startedAt.plusSeconds(45), "구매자님 소재는 면이에요");
        captions.accept(id, line, startedAt.plusSeconds(45), "다시 보낸 줄");
        Answer answer = admin.post(lines, Map.of("reason", "REPORT"));
        assertThat(answer.data().size()).isEqualTo(1);
        assertThat(answer.data().get(0).path("maskedText").asText()).isEqualTo("[이름] 소재는 면이에요");
        assertThat(
                        jdbc.sql("SELECT count(*) FROM timeline_access WHERE broadcast_id=:id")
                                .param("id", id)
                                .query(Long.class)
                                .single())
                .isOne();
        jdbc.sql("UPDATE timeline_lines SET expires_at=now() WHERE broadcast_id=:id")
                .param("id", id)
                .update();
        assertThat(admin.post(lines, Map.of("reason", "DISPUTE")).data().size()).isZero();
        captions.purge();
        assertThat(
                        jdbc.sql("SELECT count(*) FROM timeline_lines WHERE broadcast_id=:id")
                                .param("id", id)
                                .query(Long.class)
                                .single())
                .isZero();
        assertThat(admin.delete(path).status()).isEqualTo(200);
        assertThat(admin.get(path).data().asBoolean()).isFalse();
        assertThat(timelines.settings(id, broadcast.getHostId()).enabled()).isFalse();
        assertThat(
                        host.post(
                                        "/api/broadcasts/" + id + "/timeline/settings",
                                        Map.of("enabled", true, "autoSwitch", false))
                                .status())
                .isEqualTo(409);
    }

    @Test
    @DisplayName("T-373-8 코트 발화가 128초, 상품 전환이 135초여도 128초의 목차를 연다")
    void beforeSwitch() {
        startedAt = Instant.now().minusSeconds(135).truncatedTo(ChronoUnit.MILLIS);
        broadcast = fixtures.liveBroadcast(startedAt, knit, padding, coat);
        org.mockito.Mockito.when(recordings.findAll("channel-b"))
                .thenReturn(
                        List.of(
                                new Recordings.Recording(
                                        startedAt,
                                        URI.create("https://cdn.test/entry.m3u8"),
                                        "#EXTM3U\n" + "#EXTINF:2.0,\nchunk.ts\n".repeat(68))));
        videos.add(broadcast.getId(), new Channel("channel-b", "key-b", "in", "https://live.test"));
        show(knit, 10);
        long id = enable();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(128), "코트의 소재는 울이에요");
        assertThat(jobs.pending()).contains(id);
        var job = jobs.reserve(id);
        assertThat(job).isNotNull();
        assertThat(jobs.reserve(id)).isNull();
        jobs.finish(
                job,
                new TimelineAnalyzer.Result(
                        List.of(new TimelineAnalyzer.Hit(1, 3, 7)), 3, 1, 500, 30));
        assertThat(timelines.hasMark(id, coat.id(), 128000)).isTrue();
        var changed = products.findCurrent(id).orElseThrow();
        assertThat(changed.productId()).isEqualTo(coat.id());
        assertThat(changed.offsetMs()).isGreaterThanOrEqualTo(135000L);
        String path = "/api/broadcasts/" + id + "/scenes/" + coat.id() + "?atMs=128000";
        assertThat(Browser.visit(port).get(path).status()).isEqualTo(200);
        assertThat(Browser.visit(port).get("/api/broadcasts/" + id + "/timeline").data().toString())
                .contains("소재·성분")
                .doesNotContain("울이에요");
        jdbc.sql("UPDATE timeline_marks SET expires_at=now() WHERE broadcast_id=:id")
                .param("id", id)
                .update();
        assertThat(Browser.visit(port).get(path).errorCode()).isEqualTo("NOT_INTRODUCED");
        assertThat(timelines.read(id, false).marks()).allMatch(m -> m.topic().equals("상품 소개"));
        captions.purge();
        assertThat(
                        jdbc.sql("SELECT count(*) FROM timeline_marks WHERE broadcast_id=:id")
                                .param("id", id)
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    @DisplayName("T-373-9 수동 변경과 비용 초과 뒤에 자동 전환하지 않는다")
    void limits() {
        long id = enable();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1183), "코트예요");
        var job = jobs.reserve(id);
        show(padding, 1187);
        jobs.finish(job, new TimelineAnalyzer.Result(List.of(), 3, 1, 500, 30));
        assertThat(products.findCurrent(id).orElseThrow().productId()).isEqualTo(padding.id());
        jdbc.sql("UPDATE timeline_settings SET next_run_at=now() WHERE broadcast_id=:id")
                .param("id", id)
                .update();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1186), "늦게 도착한 발화");
        assertThat(jobs.reserve(id)).isNull();
        assertThat(timelines.settings(id, broadcast.getHostId()).enabled()).isTrue();
        jdbc.sql("UPDATE timeline_settings SET spent=99000 WHERE broadcast_id=:id")
                .param("id", id)
                .update();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1188), "다음 상품이에요");
        assertThat(jobs.reserve(id)).isNull();
        assertThat(timelines.settings(id, broadcast.getHostId()).enabled()).isFalse();
    }

    @Test
    @DisplayName("T-373-10 하루 추정 한도는 모든 방송이 공유하며 다시 켜도 우회할 수 없다")
    void daily() {
        long id = enable();
        var day = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Seoul"));
        jdbc.sql(
                        "INSERT INTO timeline_daily_cost(day,spent) VALUES (:day,500000) ON CONFLICT (day) DO UPDATE SET spent=500000")
                .param("day", day)
                .update();
        try {
            captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(800), "울 코트입니다");
            assertThat(jobs.reserve(id)).isNull();
            assertThat(timelines.settings(id, broadcast.getHostId()).enabled()).isFalse();
        } finally {
            jdbc.sql("DELETE FROM timeline_daily_cost WHERE day=:day").param("day", day).update();
        }
    }

    @Test
    @DisplayName("T-373-18 마지막 호출 비용을 두 방송이 동시에 예약해도 한 번만 허용한다")
    void lastReservation() throws Exception {
        long first = enable();
        var other = fixtures.liveBroadcast(startedAt, knit, coat);
        long second = other.getId();
        timelines.configure(second, other.getHostId(), true, true);
        jdbc.sql("UPDATE timeline_settings SET changed_at=:at WHERE broadcast_id=:id")
                .param("at", java.sql.Timestamp.from(startedAt))
                .param("id", second)
                .update();
        for (long id : List.of(first, second))
            captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1183), "코트예요");
        var day = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Seoul"));
        jdbc.sql(
                        "INSERT INTO timeline_daily_cost(day,spent) VALUES (:day,:spent) ON CONFLICT (day) DO UPDATE SET spent=excluded.spent")
                .param("day", day)
                .param("spent", 500000 - TimelineJobs.RESERVE)
                .update();
        try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var start = new java.util.concurrent.CyclicBarrier(2);
            var attempts =
                    List.of(first, second).stream()
                            .map(id ->
                                    pool.submit(() -> {
                                        start.await(5, java.util.concurrent.TimeUnit.SECONDS);
                                        return jobs.reserve(id) != null;
                                    }))
                            .toList();
            assertThat(attempts.get(0).get(10, java.util.concurrent.TimeUnit.SECONDS))
                    .isNotEqualTo(attempts.get(1).get(10, java.util.concurrent.TimeUnit.SECONDS));
            assertThat(
                            jdbc.sql("SELECT spent FROM timeline_daily_cost WHERE day=:day")
                                    .param("day", day)
                                    .query(Long.class)
                                    .single())
                    .isEqualTo(500000);
        } finally {
            jdbc.sql("DELETE FROM timeline_daily_cost WHERE day=:day").param("day", day).update();
        }
    }

    @Test
    @DisplayName("T-373-19 교체 전 키의 응답이 늦게 오거나 실패해도 새 분석과 판매 상품은 그대로다")
    void replacedKey() {
        long id = enable();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1183), "새 코트예요");
        var job = jobs.reserve(id);
        keys.replace(UUID.randomUUID().toString());
        jobs.failed(job);
        assertThat(timelines.settings(id, broadcast.getHostId()).enabled()).isTrue();
        jobs.finish(job, new TimelineAnalyzer.Result(List.of(), 3, 1, 500, 30));
        assertThat(products.findCurrent(id).orElseThrow().productId()).isEqualTo(knit.id());
        assertThat(timelines.hasMark(id, coat.id(), 1183000)).isFalse();
    }

    private int say(String ticket, UUID line, Instant at, String words) throws Exception {
        var body =
                Map.of("ticket", ticket, "lineId", line, "spokenAt", at.toString(), "text", words);
        var request =
                HttpRequest.newBuilder(
                                URI.create("http://localhost:" + port + "/internal/speech/lines"))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(body)))
                        .build();
        return HttpClient.newHttpClient().send(request, BodyHandlers.discarding()).statusCode();
    }

    @Test
    @DisplayName("T-373-12 실제 받아쓰기 경로에서 발화가 맞는 방송으로 한 번만 가고 두 방송이 섞이지 않는다")
    void speechToChapters() throws Exception {
        long id = enable();
        var host = Browser.as(port, broadcast.getHostId());
        var other = fixtures.liveBroadcast(startedAt, knit, coat);
        long otherId = other.getId();
        events.productChanged(other, coat.id(), startedAt.plusSeconds(30));
        timelines.configure(otherId, other.getHostId(), true, false);
        jdbc.sql("UPDATE timeline_settings SET changed_at=:at WHERE broadcast_id=:id")
                .param("at", java.sql.Timestamp.from(startedAt))
                .param("id", otherId)
                .update();
        String ticket =
                host.post("/api/broadcasts/" + id + "/speech-ticket")
                        .data()
                        .path("ticket")
                        .asText();
        String otherTicket =
                Browser.as(port, other.getHostId())
                        .post("/api/broadcasts/" + otherId + "/speech-ticket")
                        .data()
                        .path("ticket")
                        .asText();
        UUID line = UUID.randomUUID();
        assertThat(say(ticket, line, startedAt.plusSeconds(43), "구매자님 소재는 면이에요")).isEqualTo(200);
        assertThat(say(ticket, line, startedAt.plusSeconds(43), "다시 보낸 글")).isEqualTo(200);
        assertThat(say(ticket, UUID.randomUUID(), startedAt.plusSeconds(60), "연락처를 남겨주세요"))
                .isEqualTo(200);
        assertThat(say(otherTicket, UUID.randomUUID(), startedAt.plusSeconds(43), "코트는 울이에요"))
                .isEqualTo(200);
        assertThat(jobs.pending()).contains(id, otherId);
        var otherJob = jobs.reserve(otherId);
        assertThat(otherJob.input().lines()).containsExactly("코트는 울이에요");
        assertThat(otherJob.input().current()).isEqualTo(2);
        assertThat(otherJob.input().automatic()).isFalse();

        String auth = UUID.randomUUID().toString();
        var received = new AtomicReference<TimelineAnalyzer.Input>();
        HttpServer engine = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        engine.createContext(
                "/internal/timeline",
                request -> {
                    try (request) {
                        if (!("Bearer " + auth)
                                .equals(request.getRequestHeaders().getFirst("Authorization"))) {
                            request.sendResponseHeaders(403, -1);
                            return;
                        }
                        received.set(
                                json.readValue(
                                        request.getRequestBody(), TimelineAnalyzer.Input.class));
                        var result =
                                new TimelineAnalyzer.Result(
                                        List.of(new TimelineAnalyzer.Hit(1, 1, 7)), 0, 0, 240, 12);
                        byte[] bytes = json.writeValueAsBytes(result);
                        request.sendResponseHeaders(200, bytes.length);
                        request.getResponseBody().write(bytes);
                    }
                });
        engine.start();
        try {
            var client =
                    new TimelineAnalyzer(
                            "http://127.0.0.1:" + engine.getAddress().getPort(), auth, json);
            new TimelineWorker(jobs, client, scheduler).analyze(id);
        } finally {
            engine.stop(0);
        }
        assertThat(received.get().lines()).containsExactly("[이름] 소재는 면이에요");
        assertThat(received.get().current()).isOne();
        assertThat(timelines.hasMark(id, knit.id(), 43000)).isTrue();
        assertThat(timelines.hasMark(otherId, knit.id(), 43000)).isFalse();
        assertThat(jobs.pending()).doesNotContain(id, otherId);
    }

    @Test
    @DisplayName("T-373-13 비회원, 다른 진행자는 설정을 읽거나 바꿀 수 없고 담당자도 동의를 끄면 자막이 멈춘다")
    void settingsAccess() throws Exception {
        long id = enable();
        var path = "/api/broadcasts/" + id;
        var settings = path + "/timeline/settings";
        var foreign = Browser.as(port, fixtures.member(Role.SHOWHOST));
        var host = Browser.as(port, broadcast.getHostId());
        var off = Map.of("enabled", false, "autoSwitch", false);
        var guest = Browser.visit(port);
        assertThat(guest.get(settings).status()).isEqualTo(401);
        assertThat(guest.get(path + "/timeline").data().has("enabled")).isFalse();
        assertThat(foreign.get(settings).status()).isEqualTo(404);
        assertThat(foreign.post(settings, off).status()).isEqualTo(404);
        assertThat(host.get(settings).data().path("enabled").asBoolean()).isTrue();
        assertThat(host.post(settings, off).status()).isEqualTo(200);
        String ticket = host.post(path + "/speech-ticket").data().path("ticket").asText();
        assertThat(say(ticket, UUID.randomUUID(), Instant.now(), "저장하지 않을 발화")).isEqualTo(200);
        assertThat(
                        jdbc.sql("SELECT count(*) FROM timeline_lines WHERE broadcast_id=:id")
                                .param("id", id)
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    @DisplayName("T-373-14 키 교체 실패는 기존 키를 유지하고 삭제 직전 응답과 실패한 분석은 판매 상품을 바꾸지 않는다")
    void failureDoesNotSwitch() throws Exception {
        long id = enable();
        var before = keys.active().orElseThrow();
        doThrow(new IllegalStateException()).doNothing().when(vault).save(any(), anyString());
        assertThatThrownBy(() -> keys.replace(UUID.randomUUID().toString()))
                .isInstanceOf(com.tcomuse.global.error.BusinessException.class);
        assertThat(keys.active()).contains(before);
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1188), "코트는 울이에요");
        var inFlight = jobs.reserve(id);
        keys.disable();
        jobs.finish(
                inFlight,
                new TimelineAnalyzer.Result(
                        List.of(new TimelineAnalyzer.Hit(1, 3, 7)), 3, 1, 100, 25));
        assertThat(timelines.hasMark(id, coat.id(), 1188000)).isFalse();
        assertThat(products.findCurrent(id).orElseThrow().productId()).isEqualTo(knit.id());
        keys.purge();
        verify(vault).remove(before);
        enable();
        jdbc.sql("UPDATE timeline_settings SET next_run_at=now() WHERE broadcast_id=:id")
                .param("id", id)
                .update();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1191), "새 상품입니다");
        TimelineAnalyzer failing = mock(TimelineAnalyzer.class);
        when(failing.analyze(any())).thenThrow(new java.net.http.HttpTimeoutException("timeout"));
        new TimelineWorker(jobs, failing, scheduler).analyze(id);
        assertThat(timelines.settings(id, broadcast.getHostId()).stopReason()).isEqualTo("FAILED");
        assertThat(products.findCurrent(id).orElseThrow().productId()).isEqualTo(knit.id());
    }
}
