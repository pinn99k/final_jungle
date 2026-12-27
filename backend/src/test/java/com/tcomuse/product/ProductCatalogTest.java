package com.tcomuse.product;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.broadcast.Broadcast;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

/** 다른 시험의 상품도 목록에 함께 나오므로, 이 시험이 만든 상품보다 앞선 번호부터 읽거나 골라서 본다. */
@IntegrationTest
class ProductCatalogTest {

    private static final Instant EIGHT = Instant.parse("2026-12-26T11:00:00Z");

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;

    private Browser visitor;

    @BeforeEach
    void visitor() {
        visitor = Browser.visit(port);
    }

    @Test
    @DisplayName("T-76 로그인하지 않아도 방송과 상관없이 상품을 최근에 올린 것부터 본다")
    void anyoneSeesProducts() {
        long company = fixtures.member(Role.COMPANY);
        Product older = fixtures.product(company, 39_000, 1);
        Product newer = fixtures.product(company, 90_000, 1);

        Answer answer = visitor.get("/api/products?before=" + (newer.id() + 1));

        assertThat(answer.status()).isEqualTo(200);
        assertThat(ids(answer)).startsWith(newer.id(), older.id());
        JsonNode first = answer.data().at("/products/0");
        assertThat(first.path("name").asText()).isEqualTo("시험 상품");
        assertThat(first.path("imageUrl").asText()).isEqualTo("/x.svg");
        assertThat(first.path("price").asInt()).isEqualTo(90_000);
        assertThat(first.path("companyNickname").asText()).isEqualTo("시험 회원");
        assertThat(first.path("soldOut").asBoolean()).isFalse();
        assertThat(first.path("broadcastId").isNull()).isTrue();
        // 번호를 보내지 않으면 맨 앞부터다.
        assertThat(ids(visitor.get("/api/products"))).contains(newer.id());
    }

    @Test
    @DisplayName("T-76 묶음을 이어 읽으면 사이에 새 상품이 올라와도 빠지거나 겹치지 않는다")
    void pagesDoNotOverlap() {
        long company = fixtures.member(Role.COMPANY);
        List<Long> added = new ArrayList<>();
        for (int i = 0; i < ProductController.PAGE_SIZE + 5; i++) {
            added.addFirst(fixtures.product(company, 1_000, 1).id());
        }

        Answer first = visitor.get("/api/products?before=" + (added.getFirst() + 1));
        fixtures.product(company, 1_000, 1);
        long next = first.data().path("nextBefore").asLong();
        Answer second = visitor.get("/api/products?before=" + next);

        assertThat(ids(first)).isEqualTo(added.subList(0, ProductController.PAGE_SIZE));
        assertThat(ids(second))
                .startsWith(
                        added.subList(ProductController.PAGE_SIZE, added.size())
                                .toArray(Long[]::new));
    }

    @Test
    @DisplayName("T-76 더 없으면 이어 읽을 번호가 비어 있다")
    void lastPage() {
        // 1번보다 먼저 올린 상품은 없다.
        JsonNode page = visitor.get("/api/products?before=1").data();

        assertThat(page.path("products")).isEmpty();
        assertThat(page.path("nextBefore").isNull()).isTrue();
        assertThat(ProductPageResponse.of(cards(3), 3).nextBefore()).isNull();
        // 4, 3, 2번을 보냈으니 2번보다 먼저 올린 것부터 이어 읽는다.
        assertThat(ProductPageResponse.of(cards(4), 3).nextBefore()).isEqualTo(2);
        assertThat(visitor.get("/api/products?before=abc").status()).isEqualTo(400);
    }

    @Test
    @DisplayName("T-76 모든 옵션이 떨어져야 품절이고, 방송 중인 방송에 담겨야 방송 중이다")
    void soldOutAndOnAir() {
        Product product = fixtures.product(10_000, 0);
        assertThat(card(product).path("soldOut").asBoolean()).isTrue();

        jdbc.sql("INSERT INTO product_options (product_id, color, stock) VALUES (:id, '흰색', 1)")
                .param("id", product.id())
                .update();
        assertThat(card(product).path("soldOut").asBoolean()).isFalse();

        Broadcast older = fixtures.liveBroadcast(EIGHT, product);
        Broadcast newer = fixtures.liveBroadcast(EIGHT.plusSeconds(60), product);
        assertThat(card(product).path("broadcastId").asLong()).isEqualTo(newer.getId());
        // 방송 두 개에 담겨 있어도 목록에는 한 번만 나온다.
        assertThat(ids(visitor.get("/api/products?before=" + (product.id() + 1))))
                .containsOnlyOnce(product.id());
        end(newer);
        assertThat(card(product).path("broadcastId").asLong()).isEqualTo(older.getId());
        end(older);
        assertThat(card(product).path("broadcastId").isNull()).isTrue();
    }

    @Test
    @DisplayName("T-77 상품 상세에 기업이 적은 정보와 그 상품이 나오는 방송이 보인다")
    void detail() {
        Product product = fixtures.product(90_000, 1);
        jdbc.sql("UPDATE products SET material = '오리털' WHERE id = :id")
                .param("id", product.id())
                .update();
        long older = fixtures.liveBroadcast(EIGHT, product).getId();
        long newer = fixtures.liveBroadcast(EIGHT.plusSeconds(60), product).getId();
        fixtures.liveBroadcast(EIGHT, fixtures.product(1_000, 1));

        Answer answer = detail(product);

        assertThat(answer.status()).isEqualTo(200);
        JsonNode data = answer.data();
        assertThat(data.path("name").asText()).isEqualTo("시험 상품");
        assertThat(data.path("price").asInt()).isEqualTo(90_000);
        assertThat(data.path("companyNickname").asText()).isEqualTo("시험 회원");
        assertThat(data.path("soldOut").asBoolean()).isFalse();
        assertThat(data.path("material").asText()).isEqualTo("오리털");
        assertThat(data.path("care").isNull()).isTrue();
        assertThat(data.path("sizeGuide").isNull()).isTrue();
        assertThat(broadcastIds(data)).containsExactly(newer, older);
        assertThat(data.at("/broadcasts/0/title").asText()).isEqualTo("시험 방송");
        assertThat(data.at("/broadcasts/0/hostNickname").asText()).isEqualTo("시험 회원");
    }

    @Test
    @DisplayName("T-77 시작 전이거나 끝난 방송은 상세에 나오지 않는다")
    void onlyLiveBroadcasts() {
        Product product = fixtures.product(90_000, 1);
        Broadcast ended = fixtures.liveBroadcast(EIGHT, product);
        Broadcast scheduled = fixtures.liveBroadcast(EIGHT, product);
        assertThat(broadcastIds(detail(product).data())).hasSize(2);

        end(ended);
        jdbc.sql("UPDATE broadcasts SET status = 'SCHEDULED', started_at = NULL WHERE id = :id")
                .param("id", scheduled.getId())
                .update();

        assertThat(detail(product).data().path("broadcasts")).isEmpty();
    }

    @Test
    @DisplayName("T-77 없는 상품은 404, 번호가 아니면 400이고 내 상품 목록은 그대로 막혀 있다")
    void wrongAddress() {
        assertThat(visitor.get("/api/products/" + Long.MAX_VALUE).errorCode())
                .isEqualTo("NOT_FOUND");
        assertThat(visitor.get("/api/products/abc").status()).isEqualTo(400);
        assertThat(visitor.get("/api/products/mine").status()).isEqualTo(401);
        Browser buyer = Browser.as(port, fixtures.member(Role.BUYER));
        assertThat(buyer.get("/api/products/mine").status()).isEqualTo(403);
    }

    private JsonNode card(Product product) {
        return visitor.get("/api/products?before=" + (product.id() + 1)).data().at("/products/0");
    }

    private Answer detail(Product product) {
        return visitor.get("/api/products/" + product.id());
    }

    private void end(Broadcast broadcast) {
        jdbc.sql(
                        """
                        UPDATE broadcasts
                        SET status = 'ENDED', ended_at = started_at, end_reason = 'HOST'
                        WHERE id = :id
                        """)
                .param("id", broadcast.getId())
                .update();
    }

    /** 번호가 {@code count}부터 1까지인 상품. */
    private static List<ProductCardResponse> cards(int count) {
        List<ProductCardResponse> cards = new ArrayList<>();
        for (int id = count; id > 0; id--) {
            cards.add(new ProductCardResponse(id, "", "", 1, "", false, null));
        }
        return cards;
    }

    private static List<Long> ids(Answer page) {
        return numbers(page.data().path("products"));
    }

    private static List<Long> broadcastIds(JsonNode detail) {
        return numbers(detail.path("broadcasts"));
    }

    private static List<Long> numbers(JsonNode list) {
        return StreamSupport.stream(list.spliterator(), false)
                .map(each -> each.path("id").asLong())
                .toList();
    }
}
