package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import com.tcomuse.support.LiveSocket;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class CurrentProductTest {

    private static final long SHOWN_MS = 200_000;

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;

    private Product knit;
    private Product padding;
    private long id;
    private Browser host;

    @BeforeEach
    void live() {
        padding = fixtures.product(90_000, 5);
        knit = fixtures.product(padding.companyId(), 39_000, 0);
        Instant startedAt = Instant.now().minus(Duration.ofMillis(SHOWN_MS));
        // 번호가 큰 니트를 먼저 소개한다. 번호 순서로 읽으면 틀리게 하려는 것이다.
        id = fixtures.liveBroadcast(startedAt, knit, padding).getId();
        host = Browser.as(port, hostId());
    }

    @Test
    @DisplayName("T-50 로그인하지 않아도 방송의 상품을 소개할 순서대로 본다")
    void showsProducts() {
        jdbc.sql("UPDATE products SET material = '오리털', size_guide = 'M 100' WHERE id = :id")
                .param("id", padding.id())
                .update();

        JsonNode seen = read();

        assertThat(seen.path("companyNickname").asText())
                .isEqualTo(Fixtures.nicknameOf(padding.companyId()));
        assertThat(seen.path("current").isNull()).isTrue();
        assertThat(seen.path("products").findValuesAsText("name")).hasSize(2);
        assertThat(seen.at("/products/0/id").asLong()).isEqualTo(knit.id());
        assertThat(seen.at("/products/0/options/0/stock").asInt()).isZero();
        assertThat(seen.at("/products/0/material").isNull()).isTrue();
        JsonNode second = seen.at("/products/1");
        assertThat(second.path("id").asLong()).isEqualTo(padding.id());
        assertThat(second.path("price").asInt()).isEqualTo(90_000);
        assertThat(second.path("material").asText()).isEqualTo("오리털");
        assertThat(second.path("sizeGuide").asText()).isEqualTo("M 100");
        assertThat(second.path("options")).hasSize(1);
        assertThat(second.at("/options/0/id").asLong()).isEqualTo(padding.optionId());
        assertThat(second.at("/options/0/stock").asInt()).isEqualTo(5);
    }

    @Test
    @DisplayName("T-51 상품을 넘기면 소개를 시작한 방송 시각이 남고 보던 모두에게 간다")
    void introduces() {
        BlockingQueue<JsonNode> viewer = Browser.visit(port).connect().listenBroadcast(id);

        Answer first = introduce(host, knit.id());
        Answer second = introduce(host, padding.id());

        assertThat(first.status()).isEqualTo(200);
        assertThat(first.data().path("offsetMs").asLong()).isBetween(SHOWN_MS, SHOWN_MS + 30_000);
        assertThat(second.data().path("eventId").asLong())
                .isGreaterThan(first.data().path("eventId").asLong());
        for (Answer answer : List.of(first, second)) {
            JsonNode news = LiveSocket.next(viewer);
            assertThat(news.path("type").asText()).isEqualTo("PRODUCT_CHANGED");
            assertThat(news.path("broadcastId").asLong()).isEqualTo(id);
            assertThat(news.path("data")).isEqualTo(answer.data());
        }
        assertThat(read().path("current")).isEqualTo(second.data());
        assertThat(introduced()).containsExactly(knit.id(), padding.id());
    }

    @Test
    @DisplayName("T-52 여러 번 한꺼번에 눌러도 한 번만 바뀌고 소개를 시작한 때가 밀리지 않는다")
    void introducesOnce() throws Exception {
        BlockingQueue<JsonNode> viewer = Browser.visit(port).connect().listenBroadcast(id);

        List<CompletableFuture<Answer>> presses =
                IntStream.range(0, 8)
                        .mapToObj(i ->
                                CompletableFuture.supplyAsync(() -> introduce(host, padding.id())))
                        .toList();
        List<Answer> answers = presses.stream().map(CompletableFuture::join).toList();

        assertThat(answers).extracting(Answer::status).containsOnly(200);
        assertThat(answers.stream().map(Answer::data).distinct()).hasSize(1);
        assertThat(introduced()).containsExactly(padding.id());
        LiveSocket.next(viewer);
        assertThat(viewer.poll(500, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    @DisplayName("T-90 설명을 끝내면 끝낸 방송 시각이 남고, 보던 모두와 늦게 온 사람이 안다")
    void finishes() {
        BlockingQueue<JsonNode> viewer = Browser.visit(port).connect().listenBroadcast(id);
        assertThat(finish(host).errorCode()).isEqualTo("NOT_INTRODUCED");
        JsonNode shown = introduce(host, knit.id()).data();
        assertThat(shown.path("endedMs").isNull()).isTrue();

        JsonNode finished = finish(host).data();

        assertThat(finished.path("productId").asLong()).isEqualTo(knit.id());
        assertThat(finished.path("offsetMs")).isEqualTo(shown.path("offsetMs"));
        assertThat(finished.path("endedMs").asLong())
                .isBetween(shown.path("offsetMs").asLong(), SHOWN_MS + 30_000);
        assertThat(finished.path("eventId").asLong()).isGreaterThan(shown.path("eventId").asLong());
        LiveSocket.next(viewer);
        assertThat(LiveSocket.next(viewer).path("data")).isEqualTo(finished);
        assertThat(finish(host).data()).as("두 번 눌러도 끝낸 때가 밀리지 않는다").isEqualTo(finished);
        assertThat(read().path("current")).isEqualTo(finished);
        assertThat(Browser.visit(port).get("/api/broadcasts").data())
                .as("첫 화면에는 마지막으로 소개한 상품이 남는다")
                .anySatisfy(live -> {
                    assertThat(live.path("id").asLong()).isEqualTo(id);
                    assertThat(live.at("/product/price").asInt()).isEqualTo(39_000);
                });
    }

    @Test
    @DisplayName("T-90 설명을 끝낸 상품을 다시 소개하면 새로 시작한다")
    void introducesAgain() {
        introduce(host, knit.id());
        JsonNode finished = finish(host).data();

        JsonNode again = introduce(host, knit.id()).data();

        assertThat(again.path("eventId").asLong()).isGreaterThan(finished.path("eventId").asLong());
        assertThat(again.path("endedMs").isNull()).isTrue();
        assertThat(read().path("current")).isEqualTo(again);
    }

    @Test
    @DisplayName("T-91 진행하지 않는 사람과 끝난 방송에서는 설명을 끝낼 수 없다")
    void refusesToFinish() {
        JsonNode shown = introduce(host, knit.id()).data();

        assertThat(finish(Browser.visit(port)).status()).isEqualTo(401);
        assertThat(finish(member(Role.BUYER)).status()).isEqualTo(403);
        assertThat(finish(member(Role.SHOWHOST)).status()).isEqualTo(404);
        assertThat(finish(Browser.as(port, padding.companyId())).status()).isEqualTo(404);
        assertThat(read().path("current")).isEqualTo(shown);

        host.post("/api/broadcasts/" + id + "/end");
        assertThat(finish(host).errorCode()).isEqualTo("INVALID_STATE");
        assertThat(read().path("current")).isEqualTo(shown);
    }

    @Test
    @DisplayName("T-53 맡지 않은 사람, 방송에 없는 상품, 방송 중이 아닌 때는 바꿀 수 없다")
    void refuses() {
        long company = padding.companyId();
        long notHere = fixtures.product(company, 10_000, 1).id();

        assertThat(introduce(Browser.visit(port), knit.id()).status()).isEqualTo(401);
        assertThat(introduce(member(Role.BUYER), knit.id()).status()).isEqualTo(403);
        assertThat(introduce(member(Role.SHOWHOST), knit.id()).status()).isEqualTo(404);
        // 맡긴 기업도 진행하는 사람은 아니다.
        assertThat(introduce(Browser.as(port, company), knit.id()).status()).isEqualTo(404);
        assertThat(introduce(host, notHere).status()).isEqualTo(404);
        assertThat(host.post(path(), Map.of()).errorCode()).isEqualTo("VALIDATION_ERROR");

        host.post("/api/broadcasts/" + id + "/end");
        Answer late = introduce(host, knit.id());

        assertThat(late.status()).isEqualTo(409);
        assertThat(late.errorCode()).isEqualTo("INVALID_STATE");
        assertThat(introduced()).isEmpty();
    }

    @Test
    @DisplayName("T-53 직접 진행하는 기업은 자기 방송의 상품을 바꾼다")
    void companyRunsItsOwn() {
        jdbc.sql("UPDATE broadcasts SET host_id = company_id WHERE id = :id")
                .param("id", id)
                .update();

        assertThat(introduce(Browser.as(port, padding.companyId()), knit.id()).status())
                .isEqualTo(200);
        assertThat(introduce(host, padding.id()).status()).isEqualTo(404);
        assertThat(introduced()).containsExactly(knit.id());
    }

    private String path() {
        return "/api/broadcasts/" + id + "/current-product";
    }

    private Answer introduce(Browser who, long productId) {
        return who.post(path(), Map.of("productId", productId));
    }

    private Answer finish(Browser who) {
        return who.post(path() + "/end");
    }

    private Browser member(Role role) {
        return Browser.as(port, fixtures.member(role));
    }

    private JsonNode read() {
        return Browser.visit(port).get("/api/broadcasts/" + id).data();
    }

    private long hostId() {
        return jdbc.sql("SELECT host_id FROM broadcasts WHERE id = :id")
                .param("id", id)
                .query(Long.class)
                .single();
    }

    private List<Long> introduced() {
        return jdbc.sql(
                        """
                        SELECT product_id FROM broadcast_events
                        WHERE broadcast_id = :id AND product_id IS NOT NULL ORDER BY id
                        """)
                .param("id", id)
                .query(Long.class)
                .list();
    }
}
