package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Broadcast;
import com.tcomuse.support.IntegrationTest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

@IntegrationTest
class BroadcastApiTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;

    private Browser host;
    private Broadcast broadcast;
    private String path;

    @BeforeEach
    void setUp() {
        host = Browser.login(port, Browser.HOST);
        broadcast = fixtures.broadcast(fixtures.product(39_000, 10), fixtures.product(90_000, 5));
        path = "/api/broadcasts/" + broadcast.id();
    }

    @Test
    @DisplayName("T-05 맡지 않은 쇼호스트에게는 남의 방송이 없는 방송과 똑같이 보인다")
    void otherHostCannotTouch() {
        Browser other = Browser.login(port, fixtures.member("SHOWHOST"));
        host.post(path + "/start");

        for (Answer answer :
                List.of(
                        other.post(path + "/start"),
                        other.post(path + "/end"),
                        other.post(
                                path + "/current-product",
                                Map.of("productId", broadcast.product(0).id())),
                        other.get(path + "/report"),
                        other.get("/api/broadcasts/999999999/report"))) {
            assertThat(answer.status()).isEqualTo(404);
            assertThat(answer.errorCode()).isEqualTo("NOT_FOUND");
        }
        assertThat(other.get("/api/broadcasts/mine").data()).isEmpty();
        assertThat(host.get(path).data().path("status").asText()).isEqualTo("LIVE");
    }

    @Test
    @DisplayName("T-05 역할이 다르면 방송을 움직이거나 리포트를 볼 수 없다")
    void otherRolesCannotTouch() {
        Browser buyer = Browser.login(port, Browser.BUYER);
        Browser visitor = Browser.visit(port);

        for (String action : List.of("/start", "/end", "/current-product")) {
            assertThat(buyer.post(path + action).status()).as(action).isEqualTo(403);
            assertThat(visitor.post(path + action).status()).as(action).isEqualTo(401);
        }
        assertThat(buyer.get(path + "/report").status()).isEqualTo(403);
        assertThat(visitor.get(path + "/report").status()).isEqualTo(401);
        assertThat(visitor.get("/api/broadcasts/mine").status()).isEqualTo(401);
        assertThat(Browser.login(port, Browser.COMPANY).post(path + "/start").status())
                .isEqualTo(403);
    }

    @Test
    @DisplayName("T-05 리포트는 방송을 맡긴 기업과 운영자도 본다")
    void companyAndAdminSeeReport() {
        host.post(path + "/start");

        for (String email : List.of(Browser.COMPANY, Browser.ADMIN)) {
            assertThat(Browser.login(port, email).get(path + "/report").status())
                    .as(email)
                    .isEqualTo(200);
        }
        Browser otherCompany = Browser.login(port, fixtures.member("COMPANY"));
        assertThat(otherCompany.get(path + "/report").status()).isEqualTo(404);
    }

    @Test
    @DisplayName("T-06 두 번 눌러도 처음 켠 때와 끝낸 때가 그대로고, 끝난 방송은 다시 켜지지 않는다")
    void startAndEndTwice() {
        assertThat(host.post(path + "/end").errorCode()).isEqualTo("INVALID_STATE");

        Answer started = host.post(path + "/start");
        assertThat(host.post(path + "/start").data()).isEqualTo(started.data());

        Answer ended = host.post(path + "/end");
        assertThat(host.post(path + "/end").data()).isEqualTo(ended.data());

        assertThat(host.post(path + "/start").status()).isEqualTo(409);
        assertThat(
                        host.post(
                                        path + "/current-product",
                                        Map.of("productId", broadcast.product(0).id()))
                                .errorCode())
                .isEqualTo("INVALID_STATE");
        assertThat(enter(UUID.randomUUID()).errorCode()).isEqualTo("INVALID_STATE");
        assertThat(fixtures.events(broadcast)).containsExactly("STARTED", "ENDED");
    }

    @Test
    @DisplayName("T-06 켜기와 끝내기를 한꺼번에 여러 번 눌러도 한 번 켜지고 한 번 끝난다")
    void startAndEndTogether() throws Exception {
        List<Answer> starts = together(10, () -> host.post(path + "/start"));
        List<Answer> ends = together(10, () -> host.post(path + "/end"));

        assertThat(starts).allMatch(answer -> answer.status() == 200);
        assertThat(starts.stream().map(Answer::data).distinct()).hasSize(1);
        assertThat(ends).allMatch(answer -> answer.status() == 200);
        assertThat(ends.stream().map(Answer::data).distinct()).hasSize(1);
        assertThat(fixtures.events(broadcast)).containsExactly("STARTED", "ENDED");
    }

    @Test
    @DisplayName("T-07 새로고침하거나 한꺼번에 여러 번 들어와도 한 사람으로 센다")
    void entersOnce() throws Exception {
        host.post(path + "/start");
        UUID visitorId = UUID.randomUUID();

        assertThat(together(20, () -> enter(visitorId))).allMatch(a -> a.status() == 200);
        enter(UUID.randomUUID());

        assertThat(host.get(path + "/report").data().path("visitorCount").asInt()).isEqualTo(2);
    }

    @Test
    @DisplayName("T-08 상품을 한꺼번에 바꿔도 번호가 가장 큰 것이 지금 상품이다")
    void lastChangeWins() throws Exception {
        host.post(path + "/start");
        List<Callable<Answer>> taps = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            Map<String, Long> body = Map.of("productId", broadcast.product(i % 2).id());
            taps.add(() -> host.post(path + "/current-product", body));
        }

        List<JsonNode> changes = together(taps).stream().map(Answer::data).toList();

        JsonNode latest = changes.stream().max((a, b) -> Long.compare(id(a), id(b))).orElseThrow();
        assertThat(host.get(path).data().path("current")).isEqualTo(latest);
        // 이미 소개하던 상품을 또 누른 것은 적지 않으므로, 기록은 서로 다른 상품이 번갈아 나온다.
        assertThat(changes.stream().map(BroadcastApiTest::id).distinct().count())
                .isEqualTo(
                        fixtures.events(broadcast).stream()
                                .filter("PRODUCT_CHANGED"::equals)
                                .count());
    }

    @Test
    @DisplayName("T-08 이 방송에 없는 상품으로는 바꿀 수 없다")
    void rejectsUnlistedProduct() {
        host.post(path + "/start");
        Map<String, Long> unlisted = Map.of("productId", fixtures.product(1_000, 1).id());

        assertThat(host.post(path + "/current-product", unlisted).status()).isEqualTo(404);
        assertThat(host.post(path + "/current-product", Map.of()).status()).isEqualTo(400);
    }

    private Answer enter(UUID visitorId) {
        return Browser.visit(port).post(path + "/entries", Map.of("visitorId", visitorId));
    }

    private static long id(JsonNode change) {
        return change.path("eventId").asLong();
    }

    private static List<Answer> together(int times, Callable<Answer> tap) throws Exception {
        return together(Collections.nCopies(times, tap));
    }

    private static List<Answer> together(List<Callable<Answer>> taps) throws Exception {
        try (var threads = Executors.newFixedThreadPool(taps.size())) {
            List<Answer> answers = new ArrayList<>();
            for (var result : threads.invokeAll(taps)) {
                answers.add(result.get());
            }
            return answers;
        }
    }
}
