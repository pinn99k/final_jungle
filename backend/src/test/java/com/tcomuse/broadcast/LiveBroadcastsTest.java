package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.time.Instant;
import java.util.List;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

/** 다른 시험과 시연 자료의 방송도 목록에 함께 나오므로, 이 시험이 만든 방송만 골라서 본다. */
@IntegrationTest
class LiveBroadcastsTest {

    private static final Instant EIGHT = Instant.parse("2026-12-26T11:00:00Z");

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private BroadcastEventStore events;
    @Autowired private JdbcClient jdbc;

    @Test
    @DisplayName("T-17 로그인하지 않아도 방송 중인 방송을 쇼호스트, 상품, 가격과 함께 본다")
    void anyoneSeesLiveBroadcasts() {
        Broadcast broadcast = fixtures.liveBroadcast(EIGHT, fixtures.product(39_000, 1));

        Answer answer = Browser.visit(port).get("/api/broadcasts");

        assertThat(answer.status()).isEqualTo(200);
        JsonNode found = find(answer, broadcast);
        assertThat(found.path("title").asText()).isEqualTo("시험 방송");
        assertThat(found.path("hostNickname").asText()).isEqualTo("시험 회원");
        assertThat(found.path("startedAt").asText()).isEqualTo("2026-12-26T11:00:00Z");
        assertThat(found.at("/product/name").asText()).isEqualTo("시험 상품");
        assertThat(found.at("/product/imageUrl").asText()).isEqualTo("/x.svg");
        assertThat(found.at("/product/price").asInt()).isEqualTo(39_000);
    }

    @Test
    @DisplayName("T-17 최근에 켠 방송이 앞에 온다")
    void newestFirst() {
        long older = fixtures.liveBroadcast(EIGHT).getId();
        long newest = fixtures.liveBroadcast(EIGHT.plusSeconds(60)).getId();
        long oldest = fixtures.liveBroadcast(EIGHT.minusSeconds(60)).getId();

        assertThat(ids(list())).containsSubsequence(newest, older, oldest);
    }

    @Test
    @DisplayName("T-17 시작 전이거나 끝난 방송은 나오지 않는다")
    void onlyLive() {
        Broadcast ended = fixtures.liveBroadcast(EIGHT);
        Broadcast scheduled = fixtures.liveBroadcast(EIGHT);
        assertThat(ids(list())).contains(ended.getId(), scheduled.getId());

        jdbc.sql(
                        """
                        UPDATE broadcasts
                        SET status = 'ENDED', ended_at = started_at, end_reason = 'HOST'
                        WHERE id = :id
                        """)
                .param("id", ended.getId())
                .update();
        jdbc.sql("UPDATE broadcasts SET status = 'SCHEDULED', started_at = NULL WHERE id = :id")
                .param("id", scheduled.getId())
                .update();

        assertThat(ids(list())).doesNotContain(ended.getId(), scheduled.getId());
    }

    @Test
    @DisplayName("T-17 지금 소개하는 상품이 보이고, 아직 소개하지 않았으면 첫 상품이 보인다")
    void showsCurrentProduct() {
        Product first = fixtures.product(10_000, 1);
        Product second = fixtures.product(first.companyId(), 20_000, 1);
        Product third = fixtures.product(first.companyId(), 30_000, 1);
        Broadcast broadcast = fixtures.liveBroadcast(EIGHT, first, second, third);
        Broadcast other = fixtures.liveBroadcast(EIGHT, fixtures.product(70_000, 1));
        assertThat(price(broadcast)).isEqualTo(10_000);

        events.productChanged(broadcast, third.id(), EIGHT.plusSeconds(10));
        events.productChanged(broadcast, second.id(), EIGHT.plusSeconds(20));

        assertThat(price(broadcast)).isEqualTo(20_000);
        assertThat(price(other)).isEqualTo(70_000);
    }

    @Test
    @DisplayName("T-17 상품을 담지 않은 방송도 빠지지 않고 상품만 비어 있다")
    void withoutProduct() {
        Broadcast broadcast = fixtures.liveBroadcast(EIGHT);

        JsonNode found = find(list(), broadcast);

        assertThat(found.has("product")).isTrue();
        assertThat(found.path("product").isNull()).isTrue();
    }

    private Answer list() {
        return Browser.visit(port).get("/api/broadcasts");
    }

    private int price(Broadcast broadcast) {
        return find(list(), broadcast).at("/product/price").asInt();
    }

    private static List<Long> ids(Answer answer) {
        return StreamSupport.stream(answer.data().spliterator(), false)
                .map(each -> each.path("id").asLong())
                .toList();
    }

    private static JsonNode find(Answer answer, Broadcast broadcast) {
        return StreamSupport.stream(answer.data().spliterator(), false)
                .filter(each -> each.path("id").asLong() == broadcast.getId())
                .findFirst()
                .orElseThrow();
    }
}
