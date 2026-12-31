package com.tcomuse.product;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

/** 다른 시험의 상품이 섞이지 않게, 시험마다 아무도 쓰지 않는 가격대에 상품을 올리고 그 가격대만 본다. */
@IntegrationTest
class ProductSortTest {

    private static final int PAGE = ProductController.PAGE_SIZE;

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;

    private Browser visitor;

    @BeforeEach
    void visitor() {
        visitor = Browser.visit(port);
    }

    @Test
    @DisplayName("T-353-1 가격순은 방송이나 재고와 상관없이 가격대로 놓고, 가격이 같으면 최근에 올린 것이 앞에 온다")
    void sortsByPrice() {
        long cheap = fixtures.product(9_100_001, 0).id();
        long older = fixtures.product(9_100_005, 1).id();
        long dear = fixtures.product(9_100_009, 1).id();
        long newer = fixtures.product(9_100_005, 1).id();
        String mine = "&minPrice=9100000&maxPrice=9100009";

        assertThat(ids(get("sort=PRICE_LOW" + mine))).containsExactly(cheap, newer, older, dear);
        assertThat(ids(get("sort=PRICE_HIGH" + mine))).containsExactly(dear, newer, older, cheap);
        assertThat(ids(get("sort=NEWEST" + mine))).containsExactly(newer, dear, older, cheap);
        // 순서를 고르지 않으면 최신순이다.
        assertThat(ids(get(mine))).containsExactly(newer, dear, older, cheap);
    }

    @Test
    @DisplayName("T-353-1 가격이 같은 상품이 한 묶음보다 많아도, 보는 사이에 가격이 바뀌어도 빠지거나 겹치지 않는다")
    void priceFormsPages() {
        List<Long> same = new ArrayList<>();
        for (int i = 0; i < PAGE + 5; i++) {
            same.addFirst(fixtures.product(9_200_005, 1).id());
        }
        long cheap = fixtures.product(9_200_001, 1).id();
        long dear = fixtures.product(9_200_009, 1).id();
        for (String sort : List.of("PRICE_LOW", "PRICE_HIGH")) {
            boolean low = sort.equals("PRICE_LOW");
            List<Long> all = new ArrayList<>(same);
            all.addFirst(low ? cheap : dear);
            all.addLast(low ? dear : cheap);
            String mine = "sort=" + sort + "&minPrice=9200000&maxPrice=9200999";

            Answer first = get(mine);
            assertThat(ids(first)).isEqualTo(all.subList(0, PAGE));
            assertThat(ids(get(mine + "&before=" + next(first))))
                    .isEqualTo(all.subList(PAGE, all.size()));
            // 마지막에 본 상품의 값이 올라도 그 상품이 있던 자리부터 이어 읽는다.
            setPrice(all.get(PAGE - 1), 9_200_500);
            Answer second = get(mine + "&before=" + next(first));
            setPrice(all.get(PAGE - 1), 9_200_005);

            assertThat(ids(second)).containsSubsequence(all.subList(PAGE, all.size()));
            assertThat(ids(second)).doesNotContainAnyElementsOf(all.subList(0, PAGE - 1));
            assertThat(next(second)).isNull();
        }
    }

    @Test
    @DisplayName("T-353-2 가격 범위는 양쪽 끝을 넣고, 카테고리와 종류와 함께 거른다")
    void filtersByPrice() {
        long padding = fixtures.searchable("패딩", null, 9_300_002, 1).id();
        Product soldFridge = fixtures.searchable("냉장고", null, 9_300_004, 1);
        buy(member(), soldFridge, 1, "1 hour");
        long fridge = soldFridge.id();
        long sneakers = fixtures.searchable("운동화", null, 9_300_006, 1).id();
        long unknownKind = fixtures.product(9_300_008, 1).id();
        fixtures.product(9_300_009, 1);

        assertThat(ids(get("minPrice=9300002&maxPrice=9300008")))
                .containsExactly(unknownKind, sneakers, fridge, padding);
        assertThat(ids(get("minPrice=9300003&maxPrice=9300007"))).containsExactly(sneakers, fridge);
        for (String sort : List.of("NEWEST", "TRENDING", "POPULAR", "PRICE_HIGH")) {
            String fashion = "category=패션&minPrice=9300000&maxPrice=9300009&sort=" + sort;
            assertThat(ids(get(fashion))).containsExactly(sneakers, padding);
            assertThat(ids(get(fashion + "&kindId=" + kindId("패딩")))).containsExactly(padding);
            assertThat(ids(get(fashion + "&kindId=" + kindId("냉장고")))).isEmpty();
        }
        assertThat(ids(get("minPrice=9300008&maxPrice=9300002"))).isEmpty();
    }

    @Test
    @DisplayName("T-353-3 뜨는 상품은 7일 안에, 전체 인기는 지금까지 산 사람이 많은 순서이고, 한 사람은 한 번만 센다")
    void sortsByBuyers() {
        Product steady = fixtures.product(9_400_001, 1);
        Product rising = fixtures.product(9_400_002, 1);
        Product oneFan = fixtures.product(9_400_003, 1);
        long unsold = fixtures.product(9_400_004, 1).id();
        long newestUnsold = fixtures.product(9_400_005, 1).id();
        for (int i = 0; i < 3; i++) {
            buy(member(), steady, 1, "8 days");
        }
        buy(member(), rising, 1, "6 days");
        buy(member(), rising, 1, "1 hour");
        long fan = member();
        for (int i = 0; i < 5; i++) {
            buy(fan, oneFan, 90, "1 hour");
        }
        String mine = "&minPrice=9400000&maxPrice=9400009";

        assertThat(ids(get("sort=TRENDING" + mine)))
                .containsExactly(rising.id(), oneFan.id(), newestUnsold, unsold, steady.id());
        assertThat(ids(get("sort=POPULAR" + mine)))
                .containsExactly(steady.id(), rising.id(), oneFan.id(), newestUnsold, unsold);
    }

    @Test
    @DisplayName("T-353-3 색과 크기를 나눠 사도 상품 하나로 세고, 팔린 상품에서 안 팔린 상품으로 이어 읽어도 빠지거나 겹치지 않는다")
    void buyersFormPages() {
        List<Long> expected = new ArrayList<>();
        for (int i = 0; i < PAGE; i++) {
            expected.addFirst(fixtures.product(9_500_001, 1).id());
        }
        for (int i = 0; i < 4; i++) {
            Product sold = fixtures.product(9_500_001, 1);
            buy(member(), sold, 1, "1 day");
            expected.addFirst(sold.id());
        }
        Product twoOptions = fixtures.product(9_500_001, 1);
        long white =
                jdbc.sql(
                                """
                                INSERT INTO product_options (product_id, color, stock)
                                VALUES (:product, '흰색', 1) RETURNING id
                                """)
                        .param("product", twoOptions.id())
                        .query(Long.class)
                        .single();
        long buyer = member();
        buy(buyer, twoOptions, 1, "1 day");
        buy(buyer, new Product(twoOptions.id(), white, 1, 0), 1, "1 day");
        // 한 사람만 샀으니 다른 넷과 같은 자리이고, 더 늦게 올려 그 앞이다.
        expected.addFirst(twoOptions.id());
        // 팔린 상품보다 나중에 올렸어도 팔리지 않았으면 그 뒤다.
        expected.add(5, fixtures.product(9_500_001, 1).id());
        for (String sort : List.of("TRENDING", "POPULAR")) {
            String mine = "sort=" + sort + "&minPrice=9500000&maxPrice=9500009";

            Answer first = get(mine);
            Answer second = get(mine + "&before=" + next(first));

            assertThat(ids(first)).isEqualTo(expected.subList(0, PAGE));
            assertThat(ids(second)).isEqualTo(expected.subList(PAGE, expected.size()));
            assertThat(next(second)).isNull();
            // 산 사람이 있는 상품의 가운데에서 이어 읽는다.
            assertThat(ids(get(mine + "&before=1-" + expected.get(2))))
                    .isEqualTo(expected.subList(3, PAGE + 3));
        }
    }

    @Test
    @DisplayName("T-353-3 산 것을 모두 취소한 사람은 세지 않고, 일부만 취소했으면 센다")
    void skipsCanceled() {
        Product allCanceled = fixtures.product(9_600_001, 1);
        Product partlyCanceled = fixtures.product(9_600_002, 1);
        long unsold = fixtures.product(9_600_003, 1).id();
        buy(member(), allCanceled, 2, "1 hour");
        buy(member(), allCanceled, 2, "1 hour");
        buy(member(), partlyCanceled, 2, "1 hour");
        cancel(allCanceled, 2);
        cancel(partlyCanceled, 1);

        for (String sort : List.of("TRENDING", "POPULAR")) {
            assertThat(ids(get("sort=" + sort + "&minPrice=9600000&maxPrice=9600009")))
                    .containsExactly(partlyCanceled.id(), unsold, allCanceled.id());
        }
    }

    @Test
    @DisplayName("T-353-3 결제하지 않은 주문은 인기순에서 세지 않는다")
    void skipsUnpaidOrders() {
        Product pending = fixtures.product(9_700_001, 1);
        Product unpaid = fixtures.product(9_700_002, 1);
        Product paid = fixtures.product(9_700_003, 1);
        long newestUnsold = fixtures.product(9_700_004, 1).id();
        buyWithStatus(member(), pending, "PENDING");
        buyWithStatus(member(), pending, "PENDING");
        buyWithStatus(member(), unpaid, "UNPAID");
        buyWithStatus(member(), unpaid, "UNPAID");
        buyWithStatus(member(), paid, "PAID");

        for (String sort : List.of("TRENDING", "POPULAR")) {
            assertThat(ids(get("sort=" + sort + "&minPrice=9700000&maxPrice=9700009")))
                    .as(sort)
                    .containsExactly(paid.id(), newestUnsold, unpaid.id(), pending.id());
        }
    }

    @Test
    @DisplayName("T-353-4 없는 순서나 숫자가 아닌 가격, 받지 않은 자리를 보내면 400이다")
    void wrongInput() {
        for (String wrong :
                List.of(
                        "sort=CHEAP",
                        "minPrice=abc",
                        "maxPrice=99999999999",
                        "before=9900-",
                        "before=-3",
                        "before=1-2-3",
                        "before=99999999999999999999")) {
            Answer answer = get(wrong);
            assertThat(answer.status()).as(wrong).isEqualTo(400);
            assertThat(answer.body().path("error").path("message").textValue())
                    .as(wrong)
                    .doesNotContain("java");
        }
    }

    private Answer get(String params) {
        return visitor.get("/api/products?" + params);
    }

    private long member() {
        return fixtures.member(Role.BUYER);
    }

    private void buy(long buyer, Product product, int quantity, String ago) {
        long order =
                jdbc.sql(
                                """
                                INSERT INTO orders (buyer_id, request_id, total_amount, ordered_at)
                                VALUES (:buyer, :request, 1, now() - :ago::interval) RETURNING id
                                """)
                        .param("buyer", buyer)
                        .param("request", UUID.randomUUID())
                        .param("ago", ago)
                        .query(Long.class)
                        .single();
        jdbc.sql(
                        """
                        INSERT INTO order_items (order_id, option_id, product_name, unit_price, quantity)
                        VALUES (:order, :option, '시험 상품', 1, :quantity)
                        """)
                .param("order", order)
                .param("option", product.optionId())
                .param("quantity", quantity)
                .update();
    }

    private void buyWithStatus(long buyer, Product product, String status) {
        long order =
                jdbc.sql(
                                """
                                INSERT INTO orders (buyer_id, request_id, total_amount, ordered_at, status, pay_until)
                                VALUES (:buyer, :request, 1, now() - INTERVAL '1 hour', :status,
                                        CASE WHEN :status = 'PENDING' THEN now() + INTERVAL '10 minutes' END)
                                RETURNING id
                                """)
                        .param("buyer", buyer)
                        .param("request", UUID.randomUUID())
                        .param("status", status)
                        .query(Long.class)
                        .single();
        jdbc.sql(
                        """
                        INSERT INTO order_items (order_id, option_id, product_name, unit_price, quantity)
                        VALUES (:order, :option, '시험 상품', 1, 1)
                        """)
                .param("order", order)
                .param("option", product.optionId())
                .update();
    }

    /** 이 상품을 산 주문마다 {@code quantity}개를 취소한다. */
    private void cancel(Product product, int quantity) {
        jdbc.sql("UPDATE order_items SET canceled_quantity = :quantity WHERE option_id = :option")
                .param("quantity", quantity)
                .param("option", product.optionId())
                .update();
    }

    private void setPrice(long product, int price) {
        jdbc.sql("UPDATE products SET price = :price WHERE id = :id")
                .param("price", price)
                .param("id", product)
                .update();
    }

    private long kindId(String name) {
        return jdbc.sql("SELECT id FROM product_kinds WHERE name = :name")
                .param("name", name)
                .query(Long.class)
                .single();
    }

    private static String next(Answer page) {
        return page.data().path("nextBefore").textValue();
    }

    private static List<Long> ids(Answer page) {
        return page.data()
                .path("products")
                .valueStream()
                .map((JsonNode each) -> each.path("id").asLong())
                .toList();
    }
}
