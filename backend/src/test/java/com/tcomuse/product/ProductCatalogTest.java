package com.tcomuse.product;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.broadcast.Broadcast;
import com.tcomuse.product.ProductCatalogQuery.Placed;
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
        assertThat(first.path("companyNickname").asText()).isEqualTo(Fixtures.nicknameOf(company));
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
        assertThat(ProductPageResponse.of(cards(4), 3).nextBefore()).isEqualTo("2");
        assertThat(visitor.get("/api/products?before=abc").status()).isEqualTo(400);
    }

    @Test
    @DisplayName("T-187 카테고리를 고르면 그 안의 여러 종류가 최근에 올린 것부터 섞여 나오고, 종류까지 고르면 그것만 나온다")
    void filtersByCategoryAndKind() {
        Product padding = fixtures.searchable("패딩", null, 1_000, 1);
        Product fridge = fixtures.searchable("냉장고", null, 1_000, 1);
        Product sneakers = fixtures.searchable("운동화", null, 1_000, 1);
        Product unknownKind = fixtures.product(1_000, 1);
        String recent = "/api/products?before=" + (unknownKind.id() + 1);

        assertThat(ids(visitor.get(recent)))
                .startsWith(unknownKind.id(), sneakers.id(), fridge.id(), padding.id());
        // 옷과 신발은 '패션' 하나로 묶여 있다.
        assertThat(ids(visitor.get(recent + "&category=패션")))
                .startsWith(sneakers.id(), padding.id())
                .doesNotContain(fridge.id(), unknownKind.id());
        String paddingOnly = "&kindId=" + kindId("패딩");
        assertThat(ids(visitor.get(recent + "&category=패션" + paddingOnly)))
                .startsWith(padding.id())
                .doesNotContain(sneakers.id());
        assertThat(ids(visitor.get(recent + paddingOnly))).startsWith(padding.id());
        assertThat(ids(visitor.get(recent + "&category=가전" + paddingOnly))).isEmpty();
        assertThat(ids(visitor.get(recent + "&category=없는카테고리"))).isEmpty();
        // PostgreSQL의 글자에 담지 못하는 문자여도 없는 카테고리일 뿐이다.
        Answer nul = visitor.get(recent + "&category=패션%00");
        assertThat(nul.status()).isEqualTo(200);
        assertThat(ids(nul)).isEmpty();
        assertThat(visitor.get(recent + "&kindId=abc").status()).isEqualTo(400);
    }

    @Test
    @DisplayName("T-187 고른 카테고리도 묶음을 이어 읽으면 빠지거나 겹치지 않는다")
    void filteredPagesDoNotOverlap() {
        List<Long> added = new ArrayList<>();
        for (int i = 0; i < ProductController.PAGE_SIZE + 5; i++) {
            added.addFirst(fixtures.searchable(i % 2 == 0 ? "아령" : "요가매트", null, 1_000, 1).id());
        }
        String camping = "/api/products?category=스포츠·캠핑&before=";

        Answer first = visitor.get(camping + (added.getFirst() + 1));
        Answer second = visitor.get(camping + first.data().path("nextBefore").asLong());

        assertThat(ids(first)).isEqualTo(added.subList(0, ProductController.PAGE_SIZE));
        assertThat(ids(second))
                .startsWith(
                        added.subList(ProductController.PAGE_SIZE, added.size())
                                .toArray(Long[]::new));
    }

    @Test
    @DisplayName("T-187 한 종류의 상품이 한 묶음보다 많아도 최근에 올린 것부터 나온다")
    void manyProductsInOneKind() {
        List<Long> added = new ArrayList<>();
        for (int i = 0; i < ProductController.PAGE_SIZE + 5; i++) {
            added.addFirst(fixtures.searchable("아령", null, 1_000, 1).id());
        }

        Answer first =
                visitor.get("/api/products?category=스포츠·캠핑&before=" + (added.getFirst() + 1));

        assertThat(ids(first)).isEqualTo(added.subList(0, ProductController.PAGE_SIZE));
    }

    @Test
    @DisplayName("T-187 고를 수 있는 종류는 상품이 있는 것만이고, 로그인하지 않아도 본다")
    void kindsWithProducts() {
        fixtures.searchable("젖병", null, 1_000, 1);
        fixtures.searchable("구두", null, 1_000, 1);

        Answer answer = visitor.get("/api/products/kinds");

        assertThat(answer.status()).isEqualTo(200);
        assertThat(answer.data().valueStream().map(JsonNode::toString))
                .contains(
                        "{\"id\":%d,\"category\":\"유아·장난감\",\"domain\":\"유아·장난감\",\"name\":\"젖병\"}"
                                .formatted(kindId("젖병")),
                        "{\"id\":%d,\"category\":\"패션\",\"domain\":\"신발\",\"name\":\"구두\"}"
                                .formatted(kindId("구두")));
        assertThat(numbers(answer.data()))
                .containsExactlyInAnyOrderElementsOf(
                        jdbc.sql("SELECT DISTINCT kind_id FROM products WHERE kind_id IS NOT NULL")
                                .query(Long.class)
                                .list());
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
        Broadcast newer = fixtures.liveBroadcast(EIGHT.plusSeconds(60), product);
        fixtures.liveBroadcast(EIGHT, fixtures.product(1_000, 1));

        Answer answer = detail(product);

        assertThat(answer.status()).isEqualTo(200);
        JsonNode data = answer.data();
        assertThat(data.path("name").asText()).isEqualTo("시험 상품");
        assertThat(data.path("price").asInt()).isEqualTo(90_000);
        assertThat(data.path("companyNickname").asText())
                .isEqualTo(Fixtures.nicknameOf(product.companyId()));
        assertThat(data.path("soldOut").asBoolean()).isFalse();
        assertThat(data.path("extraImageUrls")).isEmpty();
        assertThat(data.path("description").isNull()).isTrue();
        assertThat(data.path("features")).hasSize(1);
        assertThat(data.at("/features/0/value").asText()).isEqualTo("오리털");
        assertThat(data.path("notices")).isEmpty();
        assertThat(data.path("options")).hasSize(1);
        assertThat(data.at("/options/0/id").asLong()).isEqualTo(product.optionId());
        assertThat(data.at("/options/0/stock").asInt()).isEqualTo(fixtures.stock(product));
        assertThat(broadcastIds(data)).containsExactly(newer.getId(), older);
        assertThat(data.at("/broadcasts/0/title").asText()).isEqualTo("시험 방송");
        assertThat(data.at("/broadcasts/0/hostNickname").asText())
                .isEqualTo(fixtures.hostNicknameOf(newer));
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

    private long kindId(String name) {
        return jdbc.sql("SELECT id FROM product_kinds WHERE name = :name")
                .param("name", name)
                .query(Long.class)
                .single();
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
    private static List<Placed> cards(int count) {
        List<Placed> cards = new ArrayList<>();
        for (int id = count; id > 0; id--) {
            cards.add(
                    new Placed(
                            new ProductCardResponse(id, "", "", 1, "", false, null),
                            new ProductPlace(0, id)));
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
