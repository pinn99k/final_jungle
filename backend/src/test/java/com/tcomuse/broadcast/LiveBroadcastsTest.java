package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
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
        assertThat(found.path("hostNickname").asText())
                .isEqualTo(fixtures.hostNicknameOf(broadcast));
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

    @Test
    @DisplayName("T-96 담은 상품 모두의 카테고리가 한 번씩 오고, 옷과 신발과 가방은 패션으로 묶인다")
    void categories() {
        assertThat(categories(liveWith("패딩", "운동화", "지갑", "코트"))).containsExactly("패션");
        assertThat(categories(liveWith("냉장고", "패딩"))).containsExactly("가전", "패션");
    }

    @Test
    @DisplayName("T-96 종류를 적지 않은 상품만 있거나 상품이 없으면 카테고리가 비어 있다")
    void withoutCategory() {
        Broadcast unknownKind = fixtures.liveBroadcast(EIGHT, fixtures.product(1_000, 1));
        Broadcast empty = fixtures.liveBroadcast(EIGHT);

        assertThat(find(list(), unknownKind).path("categories").isArray()).isTrue();
        assertThat(categories(unknownKind)).isEmpty();
        assertThat(categories(empty)).isEmpty();
    }

    @Test
    @DisplayName("T-187 담은 상품 모두의 종류가 한 번씩 오고, 종류를 적은 상품이 없으면 비어 있다")
    void kinds() {
        Broadcast broadcast = liveWith("패딩", "패딩", "냉장고");
        assertThat(find(list(), broadcast).path("kindIds"))
                .extracting(JsonNode::asLong)
                .containsExactlyInAnyOrder(kindId("패딩"), kindId("냉장고"));
        Broadcast unknownKind = fixtures.liveBroadcast(EIGHT, fixtures.product(1_000, 1));
        assertThat(find(list(), unknownKind).path("kindIds").isArray()).isTrue();
        assertThat(find(list(), unknownKind).path("kindIds")).isEmpty();
    }

    private long kindId(String name) {
        return jdbc.sql("SELECT id FROM product_kinds WHERE name = :name")
                .param("name", name)
                .query(Long.class)
                .single();
    }

    /** 이 종류의 상품을 하나씩 담은 방송. */
    private Broadcast liveWith(String... kinds) {
        long companyId = fixtures.member(Role.COMPANY);
        Product[] products = new Product[kinds.length];
        for (int i = 0; i < kinds.length; i++) {
            products[i] = fixtures.product(companyId, 10_000, 1);
            jdbc.sql(
                            """
                            UPDATE products
                            SET kind_id = (SELECT id FROM product_kinds WHERE name = :kind)
                            WHERE id = :id
                            """)
                    .param("kind", kinds[i])
                    .param("id", products[i].id())
                    .update();
        }
        return fixtures.liveBroadcast(EIGHT, products);
    }

    private List<String> categories(Broadcast broadcast) {
        return StreamSupport.stream(find(list(), broadcast).path("categories").spliterator(), false)
                .map(JsonNode::asText)
                .toList();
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
