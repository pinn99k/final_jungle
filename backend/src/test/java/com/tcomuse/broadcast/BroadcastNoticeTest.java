package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import com.tcomuse.support.LiveSocket;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class BroadcastNoticeTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private TransactionTemplate transaction;

    private Broadcast broadcast;
    private Browser host;

    @BeforeEach
    void live() {
        broadcast = fixtures.liveBroadcast(Instant.now().minusSeconds(200));
        host = Browser.as(port, broadcast.getHostId());
    }

    @Test
    @DisplayName("T-98 새 공지를 올리면 앞의 것이 내려가고, 보던 모두와 늦게 온 사람이 안다")
    void replaces() {
        BlockingQueue<JsonNode> viewer = Browser.visit(port).connect().listenBroadcast(id());
        assertThat(read().has("notice")).isTrue();
        assertThat(read().path("notice").isNull()).isTrue();

        Answer first = post(host, "  오늘만\n20% 할인  ");
        Answer second = post(host, "사은품이 다 나갔어요");

        assertThat(first.status()).isEqualTo(200);
        assertThat(first.data().path("body").asText()).isEqualTo("오늘만 20% 할인");
        assertThat(postedAt(second.data())).isAfter(postedAt(first.data()));
        for (Answer answer : List.of(first, second)) {
            JsonNode news = LiveSocket.next(viewer);
            assertThat(news.path("type").asText()).isEqualTo("NOTICE_CHANGED");
            assertThat(news.path("broadcastId").asLong()).isEqualTo(id());
            assertThat(news.path("data")).isEqualTo(answer.data());
        }
        assertThat(read().path("notice")).isEqualTo(second.data());
    }

    @ParameterizedTest(name = "T-98 DB는 공지와 올린 때 가운데 하나만 있는 것과 빈 공지를 막는다: {0}, {1}")
    @CsvSource(
            nullValues = "없음",
            value = {"없음, 2026-12-27T06:00:00Z", "오늘만 20% 할인, 없음", "' ', 2026-12-27T06:00:00Z"})
    void refusesHalf(String notice, String noticeAt) {
        assertThatThrownBy(() ->
                        jdbc.sql(
                                        "UPDATE broadcasts SET notice = :notice,"
                                                + " notice_at = CAST(:at AS timestamptz) WHERE id = :id")
                                .param("notice", notice)
                                .param("at", noticeAt)
                                .param("id", id())
                                .update())
                .hasMessageContaining("ck_broadcasts_notice");
    }

    @Test
    @DisplayName("T-98 같은 공지를 두 번 올리면 처음 것이 그대로고 소식도 한 번만 간다")
    void postsOnce() throws Exception {
        BlockingQueue<JsonNode> viewer = Browser.visit(port).connect().listenBroadcast(id());

        JsonNode first = post(host, "오늘만 20% 할인").data();
        JsonNode again = post(host, "오늘만 20% 할인").data();

        assertThat(again).isEqualTo(first);
        LiveSocket.next(viewer);
        assertThat(viewer.poll(300, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    @DisplayName("T-98 여러 공지를 한꺼번에 올려도 올린 때가 겹치지 않고, 가장 늦은 것이 남는다")
    void neverTies() {
        List<JsonNode> posted =
                IntStream.range(0, 8)
                        .mapToObj(i ->
                                CompletableFuture.supplyAsync(() -> post(host, "공지 " + i).data()))
                        .toList()
                        .stream()
                        .map(CompletableFuture::join)
                        .toList();

        assertThat(posted).extracting(BroadcastNoticeTest::postedAt).doesNotHaveDuplicates();
        assertThat(posted)
                .allSatisfy(notice ->
                        assertThat(postedAt(notice))
                                .isBeforeOrEqualTo(postedAt(read().path("notice"))));
    }

    @Test
    @DisplayName("T-98 서버 시계가 뒤로 가도 새 공지가 더 늦다")
    void clockGoesBack() {
        Instant ahead = Instant.parse("2999-01-01T00:00:00Z");
        jdbc.sql("UPDATE broadcasts SET notice = '앞의 공지', notice_at = '2999-01-01Z' WHERE id = :id")
                .param("id", id())
                .update();

        assertThat(postedAt(post(host, "새 공지").data())).isEqualTo(ahead.plusMillis(1));
    }

    @Test
    @DisplayName("T-98 진행하지 않는 사람은 공지를 올릴 수 없다")
    void onlyHost() {
        JsonNode mine = post(host, "진행자의 공지").data();

        assertThat(post(Browser.visit(port), "나도").status()).isEqualTo(401);
        assertThat(post(member(Role.BUYER), "나도").status()).isEqualTo(403);
        assertThat(post(member(Role.SHOWHOST), "나도").status()).isEqualTo(404);
        // 맡긴 기업도 진행하는 사람은 아니다.
        assertThat(post(company(), "나도").status()).isEqualTo(404);
        assertThat(read().path("notice")).isEqualTo(mine);

        jdbc.sql("UPDATE broadcasts SET host_id = company_id WHERE id = :id")
                .param("id", id())
                .update();
        assertThat(post(company(), "직접 진행하는 기업의 공지").status()).isEqualTo(200);
        assertThat(post(host, "이제 진행자가 아니다").status()).isEqualTo(404);
    }

    @Test
    @DisplayName("T-98 빈 공지, 100자가 넘는 공지, 방송 중이 아닌 때는 거절한다")
    void refuses() {
        assertThat(post(host, "   ").errorCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(post(host, "가".repeat(101)).errorCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(host.post(path(), Map.of()).errorCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(post(host, "가".repeat(100)).status()).isEqualTo(200);

        host.post("/api/broadcasts/" + id() + "/end");
        assertThat(post(host, "끝난 뒤").errorCode()).isEqualTo("INVALID_STATE");
    }

    @Test
    @DisplayName("T-98 공지를 올리는 순간 방송이 끝나면 공지는 거절되고, 끝난 방송이 되살아나지 않는다")
    void endsMeanwhile() {
        CompletableFuture<Answer> late =
                transaction.execute(status -> {
                    // 끝내는 쪽이 먼저 잡고 있는 동안 공지가 들어온다.
                    jdbc.sql(
                                    """
                                    UPDATE broadcasts
                                    SET status = 'ENDED', ended_at = now(), end_reason = 'HOST'
                                    WHERE id = :id
                                    """)
                            .param("id", id())
                            .update();
                    CompletableFuture<Answer> posting =
                            CompletableFuture.supplyAsync(() -> post(host, "끝나는 순간의 공지"));
                    assertThat(posting)
                            .as("끝내는 일이 마칠 때까지 기다린다")
                            .failsWithin(Duration.ofMillis(500))
                            .withThrowableOfType(TimeoutException.class);
                    return posting;
                });

        assertThat(late.join().errorCode()).isEqualTo("INVALID_STATE");
        assertThat(read().path("status").asText()).isEqualTo("ENDED");
        assertThat(read().path("notice").isNull()).isTrue();
    }

    private long id() {
        return broadcast.getId();
    }

    private String path() {
        return "/api/broadcasts/" + id() + "/notice";
    }

    private Answer post(Browser who, String body) {
        return who.post(path(), Map.of("body", body));
    }

    private Browser member(Role role) {
        return Browser.as(port, fixtures.member(role));
    }

    private Browser company() {
        return Browser.as(
                port,
                jdbc.sql("SELECT company_id FROM broadcasts WHERE id = :id")
                        .param("id", id())
                        .query(Long.class)
                        .single());
    }

    private JsonNode read() {
        return Browser.visit(port).get("/api/broadcasts/" + id()).data();
    }

    private static Instant postedAt(JsonNode notice) {
        return Instant.parse(notice.path("postedAt").asText());
    }
}
