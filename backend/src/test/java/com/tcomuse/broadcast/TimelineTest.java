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
        chapters.start(broadcast, product.id(), startedAt.plusSeconds(seconds));
    }

    @MockitoBean TimelineWorker worker;
    @MockitoBean TimelineVault vault;
    @Autowired TimelineKeys keys;
    @Autowired TimelineJobs jobs;
    @Autowired TimelineService timelines;
    @Autowired TimelineChapters chapters;
    @Autowired TimelineCaptions captions;
    @Autowired BroadcastRepository broadcasts;
    @Autowired JdbcClient jdbc;
    @Autowired BroadcastProductStore products;

    private long enable() {
        long id = broadcast.getId();
        keys.replace(UUID.randomUUID().toString());
        timelines.configure(id, broadcast.getHostId(), true, true);
        jdbc.sql(
                        "UPDATE timeline_settings SET changed_at=:at,next_run_at=:at WHERE broadcast_id=:id")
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
    @DisplayName("T-373-8 코트 소개 중 128초의 발화를 135초에 처리해도 128초의 목차를 연다")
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
        show(coat, 120);
        long id = enable();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(128), "코트의 소재는 울이에요");
        assertThat(jobs.pending()).contains(id);
        var job = jobs.reserve(id);
        assertThat(job).isNotNull();
        assertThat(jobs.reserve(id)).isNull();
        jobs.finish(
                job,
                new TimelineAnalyzer.Result(
                        List.of(new TimelineAnalyzer.Hit(1, 3, 7)), 0, 0, 500, 30));
        assertThat(timelines.hasMark(id, coat.id(), 128000)).isTrue();
        var changed = products.findCurrent(id).orElseThrow();
        assertThat(changed.productId()).isEqualTo(coat.id());
        assertThat(changed.offsetMs()).isEqualTo(120000L);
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
        jobs.finish(
                job,
                new TimelineAnalyzer.Result(
                        List.of(new TimelineAnalyzer.Hit(1, 1, 7)), 0, 0, 500, 30));
        assertThat(products.findCurrent(id).orElseThrow().productId()).isEqualTo(padding.id());
        readyAgain(id);
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1186), "늦게 도착한 발화");
        var delayed = jobs.reserve(id);
        assertThat(delayed.input().assigned()).containsExactly(1);
        jobs.finish(delayed, new TimelineAnalyzer.Result(List.of(), 0, 0, 10, 3));
        readyAgain(id);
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
    @DisplayName("T-401-81 한도가 차면 새 소개 기록도 막고 하루 한도가 풀리면 다시 켤 수 있다")
    void canResumeWhenDailyBudgetReturns() {
        long id = enable(), host = broadcast.getHostId();
        var day = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Seoul"));
        var before = chapters.read(id, host).marks();
        jdbc.sql(
                        "INSERT INTO timeline_daily_cost(day,spent) VALUES (:day,500000) ON CONFLICT (day) DO UPDATE SET spent=500000")
                .param("day", day)
                .update();
        try {
            captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1100), "선명한 색상");
            assertThat(jobs.reserve(id)).isNull();
            assertThat(timelines.settings(id, host).stopReason()).isEqualTo("LIMIT");
            assertThatThrownBy(() -> timelines.configure(id, host, true, false))
                    .isInstanceOf(com.tcomuse.global.error.BusinessException.class);
            assertThat(chapters.read(id, host).marks()).isEqualTo(before);
        } finally {
            jdbc.sql("DELETE FROM timeline_daily_cost WHERE day=:day").param("day", day).update();
        }
        assertThat(timelines.settings(id, host).stopReason()).isNull();
        timelines.configure(id, host, true, false);
        assertThat(timelines.settings(id, host).enabled()).isTrue();
        timelines.configure(id, host, false, false);
        jdbc.sql("UPDATE timeline_settings SET spent=99000 WHERE broadcast_id=:id")
                .param("id", id)
                .update();
        assertThat(timelines.settings(id, host).stopReason()).isEqualTo("LIMIT");
        assertThatThrownBy(() -> timelines.configure(id, host, true, false))
                .isInstanceOf(com.tcomuse.global.error.BusinessException.class);
    }

    @Test
    @DisplayName("T-373-18 마지막 호출 비용을 두 방송이 동시에 예약해도 한 번만 허용한다")
    void lastReservation() throws Exception {
        long first = enable();
        var other = fixtures.liveBroadcast(startedAt, knit, coat);
        long second = other.getId();
        events.productChanged(other, coat.id(), startedAt.plusSeconds(10));
        timelines.configure(second, other.getHostId(), true, true);
        jdbc.sql(
                        "UPDATE timeline_settings SET changed_at=:at,next_run_at=:at WHERE broadcast_id=:id")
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
        jobs.finish(
                job,
                new TimelineAnalyzer.Result(
                        List.of(new TimelineAnalyzer.Hit(1, 1, 7)), 0, 0, 500, 30));
        assertThat(products.findCurrent(id).orElseThrow().productId()).isEqualTo(knit.id());
        assertThat(timelines.hasMark(id, coat.id(), 1183000)).isFalse();
    }

    @Test
    @DisplayName("T-401-1 켜진 동안만 주제를 추가하고 꺼도 기존 기록을 수정하고 지울 수 있다")
    void manualChapters() {
        long id = broadcast.getId();
        String url = "/api/broadcasts/" + id + "/timeline";
        var host = Browser.as(port, broadcast.getHostId());
        long event = products.findCurrent(id).orElseThrow().eventId();
        var edit = Map.of("eventId", event, "productId", knit.id(), "topic", "사이즈");
        assertThat(host.post(url + "/marks", edit).status()).isEqualTo(409);
        assertThat(timelines.read(id, false).marks()).isEmpty();
        enable();
        var mark = host.post(url + "/marks", edit).data();
        assertThat(mark.path("manual").asBoolean()).isTrue();
        var history = host.get(url + "/marks").data();
        assertThat(history.path("marks")).hasSize(2);
        assertThat(history.path("introductions").get(0).path("eventId").asLong()).isEqualTo(event);
        assertThat(Browser.visit(port).get(url).data().toString())
                .contains("사이즈")
                .doesNotContain("직접/", "manual");
        assertThat(
                        host.post(
                                        url + "/marks",
                                        Map.of(
                                                "eventId",
                                                event,
                                                "productId",
                                                knit.id(),
                                                "topic",
                                                "임의 주제"))
                                .status())
                .isEqualTo(400);
        assertThat(
                        host.post(
                                        url + "/marks",
                                        Map.of(
                                                "eventId",
                                                event,
                                                "productId",
                                                coat.id(),
                                                "topic",
                                                "사이즈"))
                                .status())
                .isEqualTo(409);
        timelines.configure(id, broadcast.getHostId(), false, false);
        captions.accept(id, UUID.randomUUID(), Instant.now().minusMillis(1), "소재는 면이에요");
        assertThat(jobs.pending()).doesNotContain(id);
        assertThat(jobs.reserve(id)).isNull();
        var correction = Map.of("original", mark, "productId", coat.id(), "topic", "소재·성분");
        var corrected = host.post(url + "/marks", correction).data();
        assertThat(corrected.path("offsetMs")).isEqualTo(mark.path("offsetMs"));
        assertThat(corrected.path("productId").asLong()).isEqualTo(coat.id());
        assertThat(host.post(url + "/marks", correction).status()).isEqualTo(409);
        assertThat(products.findCurrent(id).orElseThrow().eventId()).isEqualTo(event);
        assertThat(host.post(url + "/marks/remove", corrected).status()).isEqualTo(200);
        assertThat(host.get(url + "/marks").data().path("marks")).hasSize(1);
        assertThat(timelines.read(id, false).marks())
                .extracting(TimelineService.Mark::topic)
                .containsExactly("상품 소개");
    }

    @Test
    @DisplayName("T-460-2 자유 토크 중의 발화는 다음 상품을 고른 뒤 도착해도 타임라인에 남지 않는다")
    void noChaptersDuringFreeTalk() {
        long id = enable();
        events.productCleared(broadcast, startedAt.plusSeconds(30));
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(32), "오늘은 잘 지내셨나요?");
        assertThat(jobs.reserve(id)).isNull();
        show(coat, 330);
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(329), "가격은 나중에 얘기할게요.");
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(331), "코트는 울 소재예요.");
        assertThat(
                        jdbc.sql("SELECT offset_ms FROM timeline_lines WHERE broadcast_id=:id")
                                .param("id", id)
                                .query(Long.class)
                                .list())
                .containsExactly(331000L);
        assertThat(jobs.reserve(id).input().assigned()).containsExactly(3);
        assertThat(timelines.hasMark(id, coat.id(), 330000)).isTrue();
        assertThat(timelines.hasMark(id, knit.id(), 32000)).isFalse();
    }

    @Test
    @DisplayName("T-401-2 첫 상품부터 판매자가 시작하고 같은 구간에서 바뀐 상품은 발화 시각으로 나눈다")
    void startsAndEndsManually() {
        broadcast = fixtures.liveBroadcast(startedAt, knit, padding, coat);
        long id = enable();
        long host = broadcast.getHostId();
        jdbc.sql("UPDATE products SET material='캐시미어' WHERE id=:id")
                .param("id", coat.id())
                .update();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1184), "첫 상품은 니트입니다.");
        assertThat(timelines.settings(id, host).waiting()).isZero();
        assertThat(jobs.reserve(id)).isNull();
        assertThat(products.findCurrent(id)).isEmpty();
        show(knit, 1186);
        show(coat, 1188);
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1186), "니트를 소개할게요.");
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1188), "이제 코트를 보여드려요.");
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1190), "캐시미어 혼방이에요.");
        assertThat(timelines.settings(id, host).waiting()).isEqualTo(3);
        var job = jobs.reserve(id);
        assertThat(job.input().current()).isEqualTo(3);
        assertThat(job.input().assigned()).containsExactly(1, 3, 3);
        assertThat(job.input().automatic()).isFalse();
        assertThat(job.input().details().get(2).material()).isEqualTo("캐시미어");
        assertThat(job.input().details().get(2).price()).isEqualTo(coat.price());
        assertThat(timelines.settings(id, host).analyzing()).isTrue();
        jobs.finish(
                job,
                new TimelineAnalyzer.Result(
                        List.of(
                                new TimelineAnalyzer.Hit(3, 3, 7),
                                new TimelineAnalyzer.Hit(3, 3, 27)),
                        0,
                        0,
                        100,
                        30));
        assertThat(products.findCurrent(id).orElseThrow().productId()).isEqualTo(coat.id());
        assertThat(products.introductions(id)).hasSize(2);
        assertThat(timelines.hasMark(id, knit.id(), 1186000)).isTrue();
        var done = timelines.settings(id, host);
        assertThat(done.analyzing()).isFalse();
        assertThat(done.lastAnalysis().productId()).isEqualTo(coat.id());
        assertThat(done.lastAnalysis().topics()).containsExactly("소재·성분", "사이즈");
        readyAgain(id);
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1193), "소매 길이가 길어요.");
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1198), "이 상품 소개는 여기까지예요.");
        var last = jobs.reserve(id);
        assertThat(last.input().lines()).hasSize(2);
        var finish =
                new TimelineAnalyzer.Result(
                        List.of(new TimelineAnalyzer.Hit(1, 3, 4)),
                        0,
                        0,
                        100,
                        30,
                        List.of(new TimelineAnalyzer.Change(2, 0)));
        assertThatThrownBy(() -> jobs.finish(last, finish))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(products.findCurrent(id).orElseThrow().ended()).isFalse();
        events.productCleared(broadcast, startedAt.plusSeconds(1199));
        jobs.finish(
                last,
                new TimelineAnalyzer.Result(
                        List.of(new TimelineAnalyzer.Hit(1, 3, 4)), 0, 0, 100, 30));
        assertThat(products.findCurrent(id).orElseThrow().ended()).isTrue();
        assertThat(timelines.hasMark(id, coat.id(), 1193000)).isTrue();
        assertThat(timelines.settings(id, host).lastAnalysis().action()).isEqualTo("NONE");
    }

    @Test
    @DisplayName("T-401-43 경계의 앞말은 참고만 하며 나중에 제외되면 분석 결과를 적용하지 않는다")
    void contextIsNotReplayed() {
        long id = enable();
        for (int second = 1179; second <= 1184; second++) {
            captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(second), "앞말 " + second);
        }
        jobs.finish(jobs.reserve(id), new TimelineAnalyzer.Result(List.of(), 0, 0, 20, 1));
        readyAgain(id);
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1186), "이제 패딩입니다");
        var next = jobs.reserve(id);
        assertThat(next.input().context()).containsExactly("앞말 1182", "앞말 1183", "앞말 1184");
        assertThat(next.input().lines()).containsExactly("이제 패딩입니다");
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1184), "배송지");
        jobs.finish(
                next,
                new TimelineAnalyzer.Result(
                        List.of(new TimelineAnalyzer.Hit(1, 1, 3)), 0, 0, 20, 1));
        assertThat(timelines.hasMark(id, knit.id(), 1186000)).isFalse();
        assertThat(products.findCurrent(id).orElseThrow().productId()).isEqualTo(knit.id());
        assertThat(timelines.hasMark(id, padding.id(), 1186000)).isFalse();
    }

    @Test
    @DisplayName("T-401-44 긴 침묵이나 진행자 조작 뒤에는 이전 발화를 연결하지 않는다")
    void resetContext() {
        long id = enable();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1162), "다음 상품은");
        jobs.finish(jobs.reserve(id), new TimelineAnalyzer.Result(List.of(), 0, 0, 30, 1));
        readyAgain(id);
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1184), "다가오는 순서는");
        var later = jobs.reserve(id);
        assertThat(later.input().context()).isEmpty();
        jobs.finish(later, new TimelineAnalyzer.Result(List.of(), 0, 0, 30, 1));
        readyAgain(id);
        show(padding, 1185);
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1186), "코트인데");
        var after = jobs.reserve(id);
        assertThat(after.input().current()).isEqualTo(2);
        assertThat(after.input().context()).isEmpty();
    }

    @Test
    @DisplayName("T-401-45 앞말과 합쳐서 가려야 하는 번호는 다음 분석에 전달하지 않는다")
    void splitNumberAfterAnalysis() {
        long id = enable();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1184), "일이삼사");
        jobs.finish(jobs.reserve(id), new TimelineAnalyzer.Result(List.of(), 0, 0, 20, 1));
        readyAgain(id);
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1186), "오육칠팔");
        assertThat(jobs.reserve(id)).isNull();
        assertThat(timelines.captions(id, fixtures.member(Role.ADMIN), "RECOVERY")).isEmpty();
    }

    @Test
    @DisplayName("T-401-61 전환만 먼저 적용하고 새 소개의 주제를 정기 분석에 남긴다")
    void earlySelectionKeepsTopics() {
        long id = enable();
        var host = broadcast.getHostId();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1195), "소재는 면이에요");
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1197), "이번엔 코트입니다");
        assertThat(timelines.settings(id, host).waiting()).isEqualTo(2);
        show(coat, 1196);
        assertThat(timelines.hasMark(id, knit.id(), 1195000)).isFalse();
        assertThat(products.findCurrent(id).orElseThrow().productId()).isEqualTo(coat.id());
        assertThat(timelines.settings(id, host).waiting()).isEqualTo(2);
        assertThat(timelines.settings(id, host).lastAnalysis()).isNull();
        assertThat(
                        jdbc.sql("SELECT spent FROM timeline_settings WHERE broadcast_id=:id")
                                .param("id", id)
                                .query(Long.class)
                                .single())
                .isZero();
        var regular = jobs.reserve(id);
        assertThat(regular.input().automatic()).isFalse();
        assertThat(regular.input().current()).isEqualTo(3);
        assertThat(regular.input().lines()).containsExactly("소재는 면이에요", "이번엔 코트입니다");
        assertThat(regular.input().assigned()).containsExactly(1, 3);
        assertThatThrownBy(() ->
                        new TimelineAnalyzer.Result(List.of(), 1, 1, 10, 1)
                                .validate(regular.input()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() ->
                        new TimelineAnalyzer.Result(
                                        List.of(new TimelineAnalyzer.Hit(1, 3, 7)), 0, 0, 10, 1)
                                .validate(regular.input()))
                .isInstanceOf(IllegalArgumentException.class);
        jobs.finish(
                regular,
                new TimelineAnalyzer.Result(
                        List.of(
                                new TimelineAnalyzer.Hit(1, 1, 7),
                                new TimelineAnalyzer.Hit(2, 3, 3)),
                        0,
                        0,
                        100,
                        5));
        assertThat(timelines.hasMark(id, knit.id(), 1195000)).isTrue();
        assertThat(products.introductions(id)).hasSize(2);
        assertThat(timelines.settings(id, host).waiting()).isZero();
        assertThat(timelines.settings(id, host).lastAnalysis().topics()).containsExactly("색상");
    }

    @Test
    @DisplayName("T-401-62 전환 요청을 거부하고 직전 소개의 실패로 현재 상품의 기록을 끄지 않는다")
    void immediateRetryAndCorrection() {
        long id = enable();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1197), "이번에는 코트입니다");
        assertThat(timelines.settings(id, broadcast.getHostId()).waiting()).isOne();
        var job = jobs.reserve(id);
        assertThatThrownBy(() ->
                        new TimelineAnalyzer.Result(List.of(), 3, 1, 10, 2).validate(job.input()))
                .isInstanceOf(IllegalArgumentException.class);
        show(padding, 1198);
        jobs.failed(job);
        assertThat(timelines.settings(id, broadcast.getHostId()).analyzing()).isFalse();
        assertThat(timelines.settings(id, broadcast.getHostId()).enabled()).isTrue();
        assertThat(products.findCurrent(id).orElseThrow().productId()).isEqualTo(padding.id());
        assertThat(timelines.hasMark(id, coat.id(), 1197000)).isFalse();
        assertThat(jobs.reserve(id)).isNull();
        timelines.configure(id, broadcast.getHostId(), false, false);
        assertThat(jobs.reserve(id)).isNull();
    }

    @Test
    @DisplayName("T-401-63 앞말이 나중에 가려지면 목차를 생성하지 않는다")
    void excludeBackground() {
        long id = enable();
        for (int n = 1140; n <= 1194; n += 6) {
            captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(n), "잘 보이세요");
        }
        jobs.finish(jobs.reserve(id), new TimelineAnalyzer.Result(List.of(), 0, 0, 10, 2));
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1198), "소재는 울이에요");
        readyAgain(id);
        var preview = jobs.reserve(id);
        assertThat(preview.input().background()).hasSize(9);
        assertThat(preview.input().context()).hasSize(1);
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1141), "배송지");
        jobs.finish(
                preview,
                new TimelineAnalyzer.Result(
                        List.of(new TimelineAnalyzer.Hit(1, 1, 7)), 0, 0, 10, 1));
        assertThat(timelines.hasMark(id, knit.id(), 1198000)).isFalse();
        assertThat(products.findCurrent(id).orElseThrow().productId()).isEqualTo(knit.id());
        assertThat(timelines.hasMark(id, coat.id(), 1198000)).isFalse();
    }

    @Test
    @DisplayName("T-401-67 짧은 재소개 전후에 같은 주제를 각각 저장한다")
    void earlyReturn() {
        long id = enable();
        for (int second = 1194; second <= 1197; second++) {
            captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(second), "소재가 달라요");
        }
        show(padding, 1195);
        show(knit, 1196);
        show(padding, 1197);
        var regular = jobs.reserve(id);
        assertThat(regular.input().assigned()).containsExactly(1, 2, 1, 2);
        jobs.finish(
                regular,
                new TimelineAnalyzer.Result(
                        List.of(
                                new TimelineAnalyzer.Hit(1, 1, 7),
                                new TimelineAnalyzer.Hit(3, 1, 7)),
                        0,
                        0,
                        100,
                        3));
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM timeline_marks WHERE broadcast_id=:id AND product_id=:p AND topic='소재·성분'")
                                .param("id", id)
                                .param("p", knit.id())
                                .query(Long.class)
                                .single())
                .isEqualTo(2);
    }

    @Test
    @DisplayName("T-401-70 꺼진 동안 소개한 상품은 판매 이력에만 두고 켠 순간부터 공개한다")
    void recordOnlyWhileOn() {
        long id = broadcast.getId(), hostId = broadcast.getHostId();
        var host = Browser.as(port, hostId);
        var path = "/api/broadcasts/" + id;
        var options = path + "/timeline/settings";
        var current = path + "/current-product";
        var guest = Browser.visit(port);
        keys.replace(UUID.randomUUID().toString());
        assertThat(guest.get(path + "/timeline").data().path("marks")).isEmpty();
        var on =
                Map.of(
                        "enabled",
                        true,
                        "autoSwitch",
                        false,
                        "revision",
                        timelines.settings(id, hostId).revision());
        assertThat(host.post(options, on).status()).isEqualTo(200);
        var rev = timelines.settings(id, hostId).revision();
        assertThat(timelines.settings(id, hostId).autoSwitch()).isFalse();
        var first = timelines.read(id, false).marks().getFirst();
        assertThat(first.topic()).isEqualTo("상품 소개");
        assertThat(first.offsetMs()).isGreaterThanOrEqualTo(1200000L);
        assertThat(host.post(current, Map.of("productId", padding.id())).status()).isEqualTo(200);
        assertThat(host.post(current, Map.of("productId", padding.id())).status()).isEqualTo(200);
        var active = timelines.read(id, false).marks();
        assertThat(active)
                .extracting(TimelineService.Mark::productId)
                .containsExactly(knit.id(), padding.id());
        assertThat(
                        host.post(
                                        options,
                                        Map.of(
                                                "enabled",
                                                false,
                                                "autoSwitch",
                                                false,
                                                "revision",
                                                rev))
                                .status())
                .isEqualTo(200);
        assertThat(host.post(current, Map.of("productId", coat.id())).status()).isEqualTo(200);
        var gap = Instant.now();
        captions.accept(id, UUID.randomUUID(), gap, "가격은 2만 원");
        assertThat(timelines.read(id, false).marks()).isEqualTo(active);
        var sale = products.findCurrent(id).orElseThrow();
        var stale =
                Map.of(
                        "topic",
                        "색상",
                        "productId",
                        coat.id(),
                        "eventId",
                        sale.eventId(),
                        "revision",
                        rev);
        assertThat(host.post(path + "/timeline/marks", stale).status()).isEqualTo(409);
        assertThat(
                        host.post(
                                        options,
                                        Map.of(
                                                "enabled",
                                                true,
                                                "autoSwitch",
                                                true,
                                                "revision",
                                                timelines.settings(id, hostId).revision()))
                                .status())
                .isEqualTo(200);
        assertThat(host.post(path + "/timeline/marks", stale).status()).isEqualTo(409);
        assertThat(timelines.settings(id, hostId).autoSwitch()).isFalse();
        captions.accept(id, UUID.randomUUID(), gap, "지연된 자막");
        assertThat(timelines.settings(id, hostId).waiting()).isZero();
        assertThat(products.findCurrent(id).orElseThrow()).isEqualTo(sale);
        var publicMarks = guest.get(path + "/timeline").data().path("marks");
        assertThat(publicMarks).hasSize(3);
        assertThat(publicMarks.get(2).path("offsetMs").asLong()).isGreaterThan(sale.offsetMs());
        assertThat(publicMarks.get(2).path("productId").asLong()).isEqualTo(coat.id());
        var firstEntry = chapters.read(id, hostId).marks().getFirst();
        assertThat(host.post(path + "/timeline/marks/remove", firstEntry).status()).isEqualTo(200);
        assertThat(timelines.read(id, false).marks()).isEqualTo(active);
        assertThat(products.introductions(id)).hasSize(3);
    }

    @Test
    @DisplayName("T-401-71 전환 전 자막과 종료 전 발화는 제 상품에 남고 소개 사이의 빈 시간은 제외한다")
    void gapAndDelayedCaptions() {
        long id = enable();
        events.productCleared(broadcast, startedAt.plusSeconds(1182));
        show(coat, 1186);
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1187), "크기는 작아요");
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1182), "잡담이에요");
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1181), "소재가 달라요");
        var job = jobs.reserve(id);
        assertThat(job.input().assigned()).containsExactly(1, 3);
        assertThat(job.input().lines()).containsExactly("소재가 달라요", "크기는 작아요");
        show(padding, 1190);
        jobs.finish(
                job,
                new TimelineAnalyzer.Result(
                        List.of(
                                new TimelineAnalyzer.Hit(1, 1, 7),
                                new TimelineAnalyzer.Hit(2, 3, 4)),
                        0,
                        0,
                        50,
                        10));
        assertThat(timelines.hasMark(id, knit.id(), 1181000L)).isTrue();
        assertThat(timelines.hasMark(id, coat.id(), 1187000L)).isTrue();
        assertThat(products.findCurrent(id).orElseThrow().productId()).isEqualTo(padding.id());
        assertThat(timelines.settings(id, broadcast.getHostId()).lastAnalysis().productId())
                .isEqualTo(coat.id());
    }

    @Test
    @DisplayName("T-401-76 같은 상품이라도 껐다 켠 직후 다시 설명하는 주제를 남긴다")
    void resumedTopic() {
        long id = enable(), host = broadcast.getHostId();
        var topic =
                new TimelineAnalyzer.Result(
                        List.of(new TimelineAnalyzer.Hit(1, 1, 3)), 0, 0, 40, 8);
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1184), "색상이 밝아요");
        jobs.finish(jobs.reserve(id), topic);
        timelines.configure(id, host, false, false);
        timelines.configure(id, host, true, false);
        jdbc.sql(
                        "UPDATE timeline_settings SET changed_at=:at,next_run_at=:at WHERE broadcast_id=:id")
                .param("at", java.sql.Timestamp.from(startedAt.plusSeconds(1186)))
                .param("id", id)
                .update();
        readyAgain(id);
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1187), "다른 색도 있어요");
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1188), "이 색상이 더 밝아요");
        var job = jobs.reserve(id);
        assertThat(job.input().context()).isEmpty();
        jobs.finish(
                job,
                new TimelineAnalyzer.Result(
                        List.of(
                                new TimelineAnalyzer.Hit(1, 1, 3),
                                new TimelineAnalyzer.Hit(2, 1, 3)),
                        0,
                        0,
                        40,
                        8));
        assertThat(chapters.read(id, host).marks())
                .filteredOn(mark -> mark.topic().equals("색상"))
                .extracting(TimelineChapters.Chapter::offsetMs)
                .containsExactly(1187000L, 1184000L);
    }

    @Test
    @DisplayName("T-401-77 같은 상품을 바로 다시 소개해도 앞 소개의 발화와 묶지 않는다")
    void sameItemAfterBreak() {
        long id = enable();
        events.productCleared(broadcast, startedAt.plusSeconds(1182));
        show(knit, 1183);
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1181), "지금 소개한 소재는");
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1184), "다시 설명드릴게요");
        var first = jobs.reserve(id);
        assertThat(first.input().lines()).containsExactly("지금 소개한 소재는");
        jobs.finish(first, new TimelineAnalyzer.Result(List.of(), 0, 0, 40, 8));
        assertThat(timelines.settings(id, broadcast.getHostId()).waiting()).isOne();
        readyAgain(id);
        var second = jobs.reserve(id);
        assertThat(second.input().lines()).containsExactly("다시 설명드릴게요");
        assertThat(second.input().context()).isEmpty();
        assertThat(second.input().background()).isEmpty();
        jobs.finish(second, new TimelineAnalyzer.Result(List.of(), 0, 0, 40, 8));
        assertThat(timelines.settings(id, broadcast.getHostId()).waiting()).isZero();
    }

    @Test
    @DisplayName("T-401-82 뒤늦은 같은 주제는 합치되 바로 앞의 다른 소개는 보존한다")
    void reversedTopics() {
        long id = enable(), host = broadcast.getHostId();
        events.productCleared(broadcast, startedAt.plusSeconds(1187));
        show(knit, 1189);
        var color =
                new TimelineAnalyzer.Result(
                        List.of(new TimelineAnalyzer.Hit(1, 1, 3)), 0, 0, 40, 8);
        for (int second : List.of(1194, 1190, 1185)) {
            readyAgain(id);
            captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(second), "색상을 확인하세요");
            jobs.finish(jobs.reserve(id), color);
        }
        assertThat(chapters.read(id, host).marks())
                .filteredOn(mark -> mark.topic().equals("색상"))
                .extracting(TimelineChapters.Chapter::offsetMs)
                .containsExactly(1194000L, 1185000L);
        assertThat(timelines.settings(id, host).lastAnalysis().offsetMs()).isEqualTo(1194000L);
    }

    private void readyAgain(long id) {
        // 예약 여부는 앱 시계로 판단한다. 테스트 DB와 앱 시계가 달라도 즉시 실행할 수 있게 한다.
        jdbc.sql("UPDATE timeline_settings SET next_run_at=:at WHERE broadcast_id=:id")
                .param("at", java.sql.Timestamp.from(Instant.now().truncatedTo(ChronoUnit.MILLIS)))
                .param("id", id)
                .update();
    }

    @Test
    @DisplayName("T-401-3 기록 설정 변경 뒤 늦은 응답과 실패, 예전 설정으로 저장하는 다른 탭은 교정을 덮을 수 없다")
    void revisionsAndDelayedResults() {
        long id = enable();
        long hostId = broadcast.getHostId();
        var host = Browser.as(port, hostId);
        var path = "/api/broadcasts/" + id;
        var url = path + "/timeline/settings";
        var initial = timelines.settings(id, hostId);
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1188), "코트 설명이에요.");
        var old = jobs.reserve(id);
        var manual = Map.of("enabled", false, "autoSwitch", false, "revision", initial.revision());
        assertThat(host.post(url, manual).status()).isEqualTo(200);
        assertThat(host.post(url, manual).status()).isEqualTo(409);
        var event = products.findCurrent(id).orElseThrow().eventId();
        var edit = Map.of("eventId", event, "productId", knit.id(), "topic", "세척·세탁·관리");
        assertThat(host.post(path + "/timeline/marks", edit).status()).isEqualTo(409);
        var updated = timelines.settings(id, hostId);
        assertThat(
                        host.post(
                                        url,
                                        Map.of(
                                                "enabled",
                                                true,
                                                "autoSwitch",
                                                true,
                                                "revision",
                                                updated.revision()))
                                .status())
                .isEqualTo(200);
        var mark = host.post(path + "/timeline/marks", edit).data();
        jobs.finish(
                old,
                new TimelineAnalyzer.Result(
                        List.of(new TimelineAnalyzer.Hit(1, 1, 7)), 0, 0, 200, 6));
        assertThat(timelines.hasMark(id, knit.id(), 1188000)).isFalse();
        jobs.failed(old);
        assertThat(timelines.settings(id, hostId).autoSwitch()).isFalse();
        assertThat(timelines.hasMark(id, coat.id(), 1188000)).isFalse();
        assertThat(products.findCurrent(id).orElseThrow().productId()).isEqualTo(knit.id());
        captions.accept(id, UUID.randomUUID(), Instant.now().minusMillis(1), null);
        assertThat(timelines.hasMark(id, knit.id(), mark.path("offsetMs").asLong())).isTrue();
        assertThat(host.post(path + "/current-product", Map.of("productId", padding.id())).status())
                .isEqualTo(200);
        assertThat(host.post(path + "/current-product/end", Map.of("eventId", event)).status())
                .isEqualTo(409);
        assertThat(products.findCurrent(id).orElseThrow().ended()).isFalse();
    }

    @Test
    @DisplayName("T-401-4 목차는 배정된 진행자만 고치며 종료 뒤와 다른 방송은 차단한다")
    void marksBelongToHost() {
        long id = broadcast.getId();
        var path = "/api/broadcasts/" + id + "/timeline/marks";
        long event = products.findCurrent(id).orElseThrow().eventId();
        var edit = Map.of("productId", knit.id(), "topic", "사이즈", "eventId", event);
        var guest = Browser.visit(port);
        var viewer = Browser.as(port, fixtures.member(Role.BUYER));
        var seller = Browser.as(port, knit.companyId());
        var foreign = Browser.as(port, fixtures.member(Role.SHOWHOST));
        var host = Browser.as(port, broadcast.getHostId());
        assertThat(guest.get(path).status()).isEqualTo(401);
        assertThat(viewer.post(path, edit).status()).isEqualTo(403);
        assertThat(seller.get(path).status()).isEqualTo(404);
        assertThat(foreign.post(path, edit).status()).isEqualTo(404);
        enable();
        var mark = host.post(path, edit).data();
        assertThat(seller.post(path + "/remove", mark).status()).isEqualTo(404);
        assertThat(
                        foreign.post(
                                        path,
                                        Map.of(
                                                "productId",
                                                knit.id(),
                                                "topic",
                                                "가격·할인",
                                                "original",
                                                mark))
                                .status())
                .isEqualTo(404);
        assertThat(host.get(path).data().path("marks")).hasSize(2);
        broadcast.end(EndReason.HOST, Instant.now());
        broadcasts.save(broadcast);
        assertThat(host.post(path, edit).status()).isEqualTo(409);
        assertThat(host.post(path + "/remove", mark).status()).isEqualTo(409);
    }

    @Test
    @DisplayName("T-401-5 직접 진행하는 기업은 방송을 켜기 전에 기록을 켤 수 있고 시작 전에는 분석하지 않는다")
    void prepareAutomatic() {
        keys.replace(UUID.randomUUID().toString());
        long company = knit.companyId();
        var ready = fixtures.scheduledBroadcast(company, company, Instant.now());
        long id = ready.getId();
        String path = "/api/broadcasts/" + id + "/timeline/settings";
        var seller = Browser.as(port, company);
        assertThat(seller.get(path).data().path("enabled").asBoolean()).isFalse();
        assertThat(seller.post(path, Map.of("enabled", true, "autoSwitch", true)).status())
                .isEqualTo(200);
        assertThat(seller.get(path).data().path("autoSwitch").asBoolean()).isFalse();
        assertThat(seller.get(path).data().path("enabled").asBoolean()).isTrue();
        captions.accept(id, UUID.randomUUID(), Instant.now().minusMillis(1), "아직 준비 중이에요");
        assertThat(jobs.pending()).doesNotContain(id);
    }

    @Test
    @DisplayName("T-401-6 음성 감지 설정을 바꾼 사이 도착한 응답을 버리고 꺼진 동안에는 분석하지 않는다")
    void pauseWhileAnalyzing() {
        long id = enable();
        long hostId = broadcast.getHostId();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1188), "코트를 보여드려요");
        var old = jobs.reserve(id);
        try {
            jdbc.sql("UPDATE speech_settings SET enabled=false,revision=revision+1 WHERE id=1")
                    .update();
            assertThat(timelines.settings(id, hostId).speechAvailable()).isFalse();
            readyAgain(id);
            captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1190), "소재는 울입니다");
            assertThat(jobs.pending()).doesNotContain(id);
            assertThat(jobs.reserve(id)).isNull();
            assertThat(timelines.settings(id, hostId).lastCaptionMs()).isEqualTo(1188000);
        } finally {
            jdbc.sql("UPDATE speech_settings SET enabled=true,revision=revision+1 WHERE id=1")
                    .update();
        }
        jobs.finish(
                old,
                new TimelineAnalyzer.Result(
                        List.of(new TimelineAnalyzer.Hit(1, 1, 7)), 0, 0, 90, 12));
        assertThat(timelines.hasMark(id, knit.id(), 1188000)).isFalse();
        jobs.failed(old);
        assertThat(products.findCurrent(id).orElseThrow().productId()).isEqualTo(knit.id());
        assertThat(timelines.settings(id, hostId).analyzing()).isFalse();
        assertThat(timelines.settings(id, hostId).enabled()).isTrue();
        assertThat(timelines.hasMark(id, coat.id(), 1188000)).isFalse();
    }

    @Test
    @DisplayName("T-401-7 늦은 구간은 목차만 남기고 상품 없는 잡담을 인식 결과로 표시하지 않는다")
    void lateReport() {
        long id = enable();
        long hostId = broadcast.getHostId();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1000), "패딩입니다");
        var delayed = jobs.reserve(id);
        jobs.finish(
                delayed,
                new TimelineAnalyzer.Result(
                        List.of(new TimelineAnalyzer.Hit(1, 1, 8)), 0, 0, 10, 1));
        assertThat(products.findCurrent(id).orElseThrow().productId()).isEqualTo(knit.id());
        assertThat(timelines.hasMark(id, knit.id(), 1000000)).isTrue();
        assertThat(timelines.settings(id, hostId).lastAnalysis().action()).isEqualTo("NONE");
        readyAgain(id);
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1190), "반갑습니다");
        var greeting = jobs.reserve(id);
        jobs.finish(greeting, new TimelineAnalyzer.Result(List.of(), 0, 0, 30, 1));
        var last = timelines.settings(id, hostId).lastAnalysis();
        assertThat(last.productId()).isNull();
        assertThat(last.topics()).isEmpty();
        assertThat(last.action()).isEqualTo("NONE");
    }

    @Test
    @DisplayName("T-401-8 밀린 두 구간이 합쳐 500자를 넘으면 나누고 기록을 끈 뒤에는 남은 대기를 폐기한다")
    void safeBacklog() {
        long id = enable();
        long hostId = broadcast.getHostId();
        String words = "두께는 얇아요 ".repeat(36).strip();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1000), words);
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1100), words);
        assertThat(timelines.settings(id, hostId).waiting()).isEqualTo(2);
        var first = jobs.reserve(id);
        assertThat(first.input().lines()).hasSize(1);
        assertThat(timelines.settings(id, hostId).waiting()).isOne();
        jobs.finish(first, new TimelineAnalyzer.Result(List.of(), 0, 0, 300, 2));
        timelines.configure(id, hostId, false, false);
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM timeline_lines WHERE broadcast_id=:id AND NOT processed")
                                .param("id", id)
                                .query(Long.class)
                                .single())
                .isZero();
        timelines.configure(id, hostId, true, true);
        readyAgain(id);
        assertThat(jobs.reserve(id)).isNull();
    }

    @Test
    @DisplayName("T-401-9 다른 창에서 먼저 바꾼 기록과 겹치는 수정은 기존 주제를 지우지 않는다")
    void editCollision() {
        long id = enable();
        String path = "/api/broadcasts/" + id + "/timeline/marks";
        var host = Browser.as(port, broadcast.getHostId());
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1188), "소재와 사이즈");
        var job = jobs.reserve(id);
        jobs.finish(
                job,
                new TimelineAnalyzer.Result(
                        List.of(
                                new TimelineAnalyzer.Hit(1, 1, 7),
                                new TimelineAnalyzer.Hit(1, 1, 27)),
                        0,
                        0,
                        100,
                        10));
        var rows = host.get(path).data().path("marks");
        assertThat(rows).hasSize(3);
        assertThat(
                        host.post(
                                        path,
                                        Map.of(
                                                "original",
                                                rows.get(1),
                                                "productId",
                                                knit.id(),
                                                "topic",
                                                rows.get(2).path("topic").asText()))
                                .status())
                .isEqualTo(409);
        assertThat(host.get(path).data().path("marks")).isEqualTo(rows);
        var fixed =
                host.post(
                                path,
                                Map.of(
                                        "original",
                                        rows.get(1),
                                        "productId",
                                        coat.id(),
                                        "topic",
                                        "무게"))
                        .data();
        assertThat(fixed.path("manual").asBoolean()).isTrue();
        assertThat(host.post(path + "/remove", rows.get(1)).status()).isEqualTo(409);
        assertThat(host.get(path).data().path("marks")).hasSize(3);
    }

    @Test
    @DisplayName("T-401-28 한 구간에서 같은 상품을 다시 소개하면 주제도 다시 적는다")
    void revisitWithinWindow() {
        broadcast = fixtures.liveBroadcast(startedAt, knit, padding, coat);
        long id = enable();
        show(knit, 1185);
        show(padding, 1188);
        show(knit, 1189);
        for (int i = 0; i < 4; i++)
            captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1186 + i), "소재와 색상");
        var job = jobs.reserve(id);
        jobs.finish(
                job,
                new TimelineAnalyzer.Result(
                        List.of(
                                new TimelineAnalyzer.Hit(1, 1, 7),
                                        new TimelineAnalyzer.Hit(1, 1, 3),
                                new TimelineAnalyzer.Hit(2, 1, 7),
                                        new TimelineAnalyzer.Hit(4, 1, 7)),
                        0,
                        0,
                        110,
                        20));
        var marks = chapters.read(id, broadcast.getHostId()).marks();
        assertThat(marks)
                .filteredOn(m -> m.topic().equals("소재·성분"))
                .extracting(TimelineChapters.Chapter::offsetMs)
                .containsExactly(1189000L, 1186000L);
        assertThat(marks)
                .filteredOn(m -> m.topic().equals("상품 소개"))
                .extracting(TimelineChapters.Chapter::productId)
                .containsExactly(knit.id(), padding.id(), knit.id());
        assertThat(timelines.settings(id, broadcast.getHostId()).lastAnalysis().topics())
                .containsExactly("소재·성분");
        assertThat(products.introductions(id)).hasSize(3);
    }

    @Test
    @DisplayName("T-401-29 다른 창에서 먼저 고친 상품은 늦은 시작·전환으로 덮지 않는다")
    void staleIntroduction() {
        broadcast = fixtures.liveBroadcast(startedAt, knit, padding, coat);
        long id = broadcast.getId();
        var host = Browser.as(port, broadcast.getHostId());
        var url = "/api/broadcasts/" + id + "/current-product";
        var first = host.post(url, Map.of("productId", knit.id(), "eventId", 0)).data();
        long previous = first.path("eventId").asLong();
        assertThat(previous).isPositive();
        assertThat(host.post(url, Map.of("productId", coat.id(), "eventId", previous)).status())
                .isEqualTo(200);
        for (long stale : List.of(0L, previous)) {
            assertThat(host.post(url, Map.of("productId", padding.id(), "eventId", stale)).status())
                    .isEqualTo(409);
        }
        assertThat(products.findCurrent(id).orElseThrow().productId()).isEqualTo(coat.id());
        assertThat(host.post(url, Map.of("productId", padding.id())).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("T-401-30 저장한 결과를 다시 읽고 뒤늦은 제외는 수동으로 고친 주제를 남긴다")
    void persistAndExclude() {
        long id = enable(), host = broadcast.getHostId();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1187), "소재와 색상");
        var job = jobs.reserve(id);
        jobs.finish(
                job,
                new TimelineAnalyzer.Result(
                        List.of(
                                new TimelineAnalyzer.Hit(1, 1, 7),
                                new TimelineAnalyzer.Hit(1, 1, 3)),
                        0,
                        0,
                        110,
                        20));
        var state = timelines.settings(id, host);
        var fresh = new TimelineProgress(jdbc);
        assertThat(fresh.read(id).last()).isEqualTo(state.lastAnalysis());
        assertThat(fresh.analyzing(id, state.revision())).isFalse();
        var original =
                chapters.read(id, host).marks().stream()
                        .filter(m -> !m.manual())
                        .findFirst()
                        .orElseThrow();
        var edited =
                chapters.save(
                        id, host, new TimelineChapters.Edit(knit.id(), "무게", null, original, null));
        assertThat(edited.manual()).isTrue();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1189), "배송지");
        assertThat(timelines.settings(id, host).lastAnalysis()).isNull();
        assertThat(chapters.read(id, host).marks())
                .filteredOn(m -> !m.topic().equals("상품 소개"))
                .containsExactly(edited);
    }

    @Test
    @DisplayName("T-401-34 연결을 잃으면 자막 저장과 예약을 멈추고 기록을 끌 수 있다")
    void noConnectionNoProcessing() {
        long id = enable(), host = broadcast.getHostId();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1187), "소재와 색상");
        UUID key = keys.active().orElseThrow();
        jdbc.sql(
                        "UPDATE timeline_keys SET active=false,cleanup_after=now()+interval '1 hour' WHERE id=:key")
                .param("key", key)
                .update();
        try {
            var saved = timelines.settings(id, host);
            assertThat(saved.enabled()).isTrue();
            assertThat(saved.stopReason()).isEqualTo("UNAVAILABLE");
            captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1190), "무게");
            assertThat(jobs.pending()).doesNotContain(id);
            assertThat(jobs.reserve(id)).isNull();
            assertThat(
                            jdbc.sql("SELECT count(*) FROM timeline_lines WHERE broadcast_id=:id")
                                    .param("id", id)
                                    .query(Long.class)
                                    .single())
                    .isEqualTo(1);
            timelines.configure(id, host, false, false, saved.revision());
        } finally {
            jdbc.sql("UPDATE timeline_keys SET active=true,cleanup_after=now() WHERE id=:key")
                    .param("key", key)
                    .update();
        }
        assertThat(timelines.settings(id, host).enabled()).isFalse();
    }

    @Test
    @DisplayName("T-401-35 마지막 분석은 기록을 꺼도 남고 보존 기한이 지나면 비운다")
    void analysisExpiry() {
        long id = enable(), host = broadcast.getHostId();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1187), "색상은 흰색이에요");
        jobs.finish(
                jobs.reserve(id),
                new TimelineAnalyzer.Result(
                        List.of(new TimelineAnalyzer.Hit(1, 1, 3)), 0, 0, 110, 20));
        var result = timelines.settings(id, host).lastAnalysis();
        assertThat(result).isNotNull();
        timelines.configure(id, host, false, false);
        assertThat(timelines.settings(id, host).lastAnalysis()).isEqualTo(result);
        jdbc.sql("UPDATE timeline_settings SET last_expires_at=now() WHERE broadcast_id=:id")
                .param("id", id)
                .update();
        assertThat(timelines.settings(id, host).lastAnalysis()).isNull();
        captions.purge();
        assertThat(
                        jdbc.sql(
                                        "SELECT last_action IS NULL AND last_event_id IS NULL AND cardinality(last_topics)=0 FROM timeline_settings WHERE broadcast_id=:id")
                                .param("id", id)
                                .query(Boolean.class)
                                .single())
                .isTrue();
    }

    @Test
    @DisplayName("T-401-24 자동 분석을 중단한 뒤에는 중단 전에 읽은 설정으로 다시 켤 수 없다")
    void stopInvalidatesOldForm() {
        long id = enable();
        long hostId = broadcast.getHostId();
        var url = "/api/broadcasts/" + id + "/timeline/settings";
        var host = Browser.as(port, hostId);
        var old = timelines.settings(id, hostId).revision();
        var form = Map.of("enabled", true, "autoSwitch", true, "revision", old);
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1188), "안녕하세요.");
        jobs.failed(jobs.reserve(id));
        var stopped = timelines.settings(id, hostId);
        assertThat(stopped.stopReason()).isEqualTo("FAILED");
        assertThat(stopped.revision()).isNotEqualTo(old);
        assertThat(host.post(url, form).status()).isEqualTo(409);
        assertThat(timelines.settings(id, hostId).enabled()).isFalse();
        timelines.configure(id, hostId, true, true, stopped.revision());
        var changed = timelines.settings(id, hostId).revision();
        keys.disable();
        keys.replace(UUID.randomUUID().toString());
        assertThat(
                        host.post(
                                        url,
                                        Map.of(
                                                "enabled",
                                                true,
                                                "autoSwitch",
                                                true,
                                                "revision",
                                                changed))
                                .status())
                .isEqualTo(409);
        assertThat(timelines.settings(id, hostId).enabled()).isFalse();
    }

    @Test
    @DisplayName("T-401-25 소개 순서와 맞지 않는 주제, 종료 뒤 주제, 뒤집힌 전환은 쓰지 않는다")
    void invalidChangeSequence() {
        long id = enable();
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1185), "패딩입니다");
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1187), "사이즈입니다");
        var job = jobs.reserve(id);
        var next = new TimelineAnalyzer.Change(1, 2);
        var end = new TimelineAnalyzer.Change(2, 0);
        var misplaced = new TimelineAnalyzer.Hit(1, 1, 27);
        var after = new TimelineAnalyzer.Hit(2, 2, 27);
        for (var response :
                List.of(
                        new TimelineAnalyzer.Result(List.of(misplaced), 2, 1, 10, 5, List.of(next)),
                        new TimelineAnalyzer.Result(
                                List.of(after), 0, 0, 10, 5, List.of(next, end)),
                        new TimelineAnalyzer.Result(List.of(), 2, 1, 10, 5, List.of(end, next)),
                        new TimelineAnalyzer.Result(List.of(), 2, 1, 10, 5, List.of(next, next)),
                        new TimelineAnalyzer.Result(List.of(), 3, 1, 10, 5, List.of(next)))) {
            assertThatThrownBy(() -> jobs.finish(job, response))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        jobs.failed(job);
        assertThat(timelines.hasMark(id, padding.id(), 1185000)).isFalse();
        assertThat(timelines.hasMark(id, knit.id(), 1185000)).isFalse();
        assertThat(products.findCurrent(id).orElseThrow().productId()).isEqualTo(knit.id());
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
        jdbc.sql(
                        "UPDATE timeline_settings SET changed_at=:at,next_run_at=:at WHERE broadcast_id=:id")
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
                        List.of(new TimelineAnalyzer.Hit(1, 1, 7)), 0, 0, 100, 25));
        assertThat(timelines.hasMark(id, coat.id(), 1188000)).isFalse();
        assertThat(products.findCurrent(id).orElseThrow().productId()).isEqualTo(knit.id());
        keys.purge();
        verify(vault).remove(before);
        enable();
        readyAgain(id);
        captions.accept(id, UUID.randomUUID(), startedAt.plusSeconds(1191), "새 상품입니다");
        TimelineAnalyzer failing = mock(TimelineAnalyzer.class);
        when(failing.analyze(any())).thenThrow(new java.net.http.HttpTimeoutException("timeout"));
        new TimelineWorker(jobs, failing, scheduler).analyze(id);
        assertThat(timelines.settings(id, broadcast.getHostId()).stopReason()).isEqualTo("FAILED");
        assertThat(products.findCurrent(id).orElseThrow().productId()).isEqualTo(knit.id());
    }
}
