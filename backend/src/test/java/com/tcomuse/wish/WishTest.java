package com.tcomuse.wish;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class WishTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;

    private long buyerId;
    private Browser buyer;

    @BeforeEach
    void setUp() {
        buyerId = fixtures.member(Role.BUYER);
        buyer = Browser.as(port, buyerId);
    }

    @Test
    @DisplayName("T-354-1 상품을 찜하고 ID 목록과 찜 목록에서 최근순으로 본 뒤 해제한다")
    void addListAndRemoveInRecentOrder() {
        long companyId = fixtures.member(Role.COMPANY);
        Product older = fixtures.product(companyId, 30_000, 5);
        Product newer = fixtures.product(companyId, 45_000, 5);
        Product sameTimeHigher = fixtures.product(companyId, 20_000, 5);

        assertThat(buyer.put("/api/wishes/" + older.id()).status()).isEqualTo(200);
        assertThat(buyer.put("/api/wishes/" + newer.id()).status()).isEqualTo(200);
        assertThat(buyer.put("/api/wishes/" + sameTimeHigher.id()).status()).isEqualTo(200);
        // 같은 시각일 때는 product_id 내림차순, 시각이 다르면 최근 시각이 먼저 온다.
        Instant base = Instant.parse("2026-12-31T01:00:00Z");
        setWishedAt(buyerId, older.id(), base);
        setWishedAt(buyerId, newer.id(), base.plusSeconds(10));
        setWishedAt(buyerId, sameTimeHigher.id(), base.plusSeconds(10));

        Answer idsAnswer = buyer.get("/api/wishes/ids");
        assertThat(idsAnswer.status()).isEqualTo(200);
        assertThat(longList(idsAnswer.data().path("productIds")))
                .containsExactly(sameTimeHigher.id(), newer.id(), older.id());

        Answer listAnswer = buyer.get("/api/wishes");
        assertThat(listAnswer.status()).isEqualTo(200);
        JsonNode items = listAnswer.data().path("items");
        assertThat(items).hasSize(3);
        assertThat(items.get(0).path("productId").asLong()).isEqualTo(sameTimeHigher.id());
        assertThat(items.get(0).path("name").asText()).isEqualTo("시험 상품");
        assertThat(items.get(0).path("imageUrl").asText()).isEqualTo("/x.svg");
        assertThat(items.get(0).path("companyNickname").asText())
                .isEqualTo(Fixtures.nicknameOf(companyId));
        assertThat(items.get(0).path("currentPrice").asInt()).isEqualTo(20_000);
        assertThat(items.get(0).path("wishedPrice").asInt()).isEqualTo(20_000);
        assertThat(items.get(0).path("priceDrop").asInt()).isZero();
        assertThat(items.get(0).path("soldOut").asBoolean()).isFalse();
        assertThat(items.get(0).path("wishedAt").asText()).isNotBlank();
        assertThat(items.get(1).path("productId").asLong()).isEqualTo(newer.id());
        assertThat(items.get(2).path("productId").asLong()).isEqualTo(older.id());

        assertThat(buyer.delete("/api/wishes/" + newer.id()).status()).isEqualTo(200);
        assertThat(longList(buyer.get("/api/wishes/ids").data().path("productIds")))
                .containsExactly(sameTimeHigher.id(), older.id());
        assertThat(buyer.get("/api/wishes").data().path("items")).hasSize(2);
    }

    @Test
    @DisplayName("T-354-2 찜한 뒤 가격이 내렸을 때만 인하 금액이 나오고, 해제 후 다시 찜하면 새 가격이 기준이다")
    void priceDropAndRewishBaseline() {
        Product dropped = fixtures.product(50_000, 5);
        Product raised = fixtures.product(50_000, 5);
        Product same = fixtures.product(50_000, 5);

        assertThat(buyer.put("/api/wishes/" + dropped.id()).status()).isEqualTo(200);
        assertThat(buyer.put("/api/wishes/" + raised.id()).status()).isEqualTo(200);
        assertThat(buyer.put("/api/wishes/" + same.id()).status()).isEqualTo(200);

        fixtures.changePrice(dropped, 45_000);
        fixtures.changePrice(raised, 60_000);

        JsonNode items = buyer.get("/api/wishes").data().path("items");
        JsonNode droppedItem = findItem(items, dropped.id());
        assertThat(droppedItem.path("wishedPrice").asInt()).isEqualTo(50_000);
        assertThat(droppedItem.path("currentPrice").asInt()).isEqualTo(45_000);
        assertThat(droppedItem.path("priceDrop").asInt()).isEqualTo(5_000);

        JsonNode raisedItem = findItem(items, raised.id());
        assertThat(raisedItem.path("wishedPrice").asInt()).isEqualTo(50_000);
        assertThat(raisedItem.path("currentPrice").asInt()).isEqualTo(60_000);
        assertThat(raisedItem.path("priceDrop").asInt()).isZero();

        JsonNode sameItem = findItem(items, same.id());
        assertThat(sameItem.path("priceDrop").asInt()).isZero();

        // 해제 후 다시 찜하면 현재 가격(45,000원)이 새 기준이 된다.
        assertThat(buyer.delete("/api/wishes/" + dropped.id()).status()).isEqualTo(200);
        assertThat(buyer.put("/api/wishes/" + dropped.id()).status()).isEqualTo(200);
        JsonNode rewished = findItem(buyer.get("/api/wishes").data().path("items"), dropped.id());
        assertThat(rewished.path("wishedPrice").asInt()).isEqualTo(45_000);
        assertThat(rewished.path("currentPrice").asInt()).isEqualTo(45_000);
        assertThat(rewished.path("priceDrop").asInt()).isZero();

        fixtures.changePrice(dropped, 40_000);
        JsonNode droppedAgain =
                findItem(buyer.get("/api/wishes").data().path("items"), dropped.id());
        assertThat(droppedAgain.path("wishedPrice").asInt()).isEqualTo(45_000);
        assertThat(droppedAgain.path("priceDrop").asInt()).isEqualTo(5_000);
    }

    @Test
    @DisplayName("T-354-3 이미 찜한 상품을 다시 찜해도 처음 가격과 시각이 유지되고, 없는 찜을 해제해도 성공한다")
    void idempotentPutAndDelete() {
        Product product = fixtures.product(50_000, 5);
        assertThat(buyer.put("/api/wishes/" + product.id()).status()).isEqualTo(200);
        Instant initialAt = Instant.parse("2026-12-31T00:00:00Z");
        setWishedAt(buyerId, product.id(), initialAt);

        // 가격이 바뀐 뒤 같은 상품에 중복 PUT을 보내도 처음 가격과 시각을 덮어쓰지 않는다.
        fixtures.changePrice(product, 35_000);
        assertThat(buyer.put("/api/wishes/" + product.id()).status()).isEqualTo(200);

        JsonNode item = findItem(buyer.get("/api/wishes").data().path("items"), product.id());
        assertThat(item.path("wishedPrice").asInt()).isEqualTo(50_000);
        assertThat(Instant.parse(item.path("wishedAt").asText())).isEqualTo(initialAt);

        // 찜하지 않은 상품이나 이미 해제한 상품을 여러 번 DELETE해도 200이다.
        assertThat(buyer.delete("/api/wishes/" + product.id()).status()).isEqualTo(200);
        assertThat(buyer.delete("/api/wishes/" + product.id()).status()).isEqualTo(200);
        assertThat(buyer.delete("/api/wishes/999999999").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("T-354-4 500개를 넘겨 찜할 수 없고, 500개가 꽉 찬 상태에서도 이미 찜한 상품의 중복 요청은 성공한다")
    void limit500AndDuplicateAllowedWhenFull() {
        List<Long> wishedIds = seedWishes(buyerId, WishService.MAX_WISHES);
        Product extra = fixtures.product(10_000, 5);

        Answer rejected = buyer.put("/api/wishes/" + extra.id());
        assertThat(rejected.status()).isEqualTo(400);
        assertThat(rejected.errorCode()).isEqualTo("WISH_LIMIT_EXCEEDED");
        assertThat(rejected.body().at("/error/message").asText())
                .isEqualTo("최대 500개까지 찜할 수 있어요. 찜한 상품에서 정리해 주세요.");

        // 500개가 꽉 찬 상태에서도 이미 찜한 상품의 중복 PUT은 200이다.
        assertThat(buyer.put("/api/wishes/" + wishedIds.get(0)).status()).isEqualTo(200);
        assertThat(wishCount(buyerId)).isEqualTo(WishService.MAX_WISHES);

        // 하나를 해제하면 새 상품을 찜할 수 있다.
        assertThat(buyer.delete("/api/wishes/" + wishedIds.get(0)).status()).isEqualTo(200);
        assertThat(buyer.put("/api/wishes/" + extra.id()).status()).isEqualTo(200);
        assertThat(wishCount(buyerId)).isEqualTo(WishService.MAX_WISHES);
    }

    @Test
    @DisplayName("T-354-5 여러 기기에서 동시에 찜을 눌러도 500개 상한을 넘지 않는다")
    void concurrentAddsRespectLimit500() throws Exception {
        int existing = WishService.MAX_WISHES - 5;
        seedWishes(buyerId, existing);
        long companyId = fixtures.member(Role.COMPANY);
        int concurrentRequests = 12;
        List<Product> candidates = new ArrayList<>();
        for (int i = 0; i < concurrentRequests; i++) {
            candidates.add(fixtures.product(companyId, 10_000, 5));
        }

        CountDownLatch ready = new CountDownLatch(concurrentRequests);
        CountDownLatch start = new CountDownLatch(1);
        List<Callable<Answer>> tasks = new ArrayList<>();
        for (Product product : candidates) {
            tasks.add(() -> {
                ready.countDown();
                start.await();
                return buyer.put("/api/wishes/" + product.id());
            });
        }

        List<Answer> answers = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(concurrentRequests)) {
            List<Future<Answer>> futures = new ArrayList<>();
            for (Callable<Answer> task : tasks) {
                futures.add(pool.submit(task));
            }
            ready.await();
            start.countDown();
            for (Future<Answer> future : futures) {
                answers.add(future.get());
            }
        }

        assertThat(answers).filteredOn(answer -> answer.status() == 200).hasSize(5);
        assertThat(answers)
                .filteredOn(answer -> answer.status() != 200)
                .hasSize(concurrentRequests - 5)
                .allMatch(answer ->
                        answer.status() == 400 && answer.errorCode().equals("WISH_LIMIT_EXCEEDED"));
        assertThat(wishCount(buyerId)).isEqualTo(WishService.MAX_WISHES);
    }

    @Test
    @DisplayName("T-354-6 품절된 상품도 찜 목록에 품절 표시로 남고, 없는 상품은 찜할 수 없다")
    void soldOutRemainsAndMissingProductReturns404() {
        Product product = fixtures.product(25_000, 3);
        assertThat(buyer.put("/api/wishes/" + product.id()).status()).isEqualTo(200);

        jdbc.sql("UPDATE product_options SET stock = 0 WHERE product_id = :id")
                .param("id", product.id())
                .update();

        JsonNode item = findItem(buyer.get("/api/wishes").data().path("items"), product.id());
        assertThat(item.path("soldOut").asBoolean()).isTrue();

        Answer missing = buyer.put("/api/wishes/999999999");
        assertThat(missing.status()).isEqualTo(404);
        assertThat(missing.errorCode()).isEqualTo("NOT_FOUND");
    }

    @Test
    @DisplayName("T-354-7 찜은 로그인한 소비자만 쓰고, 남의 찜 목록은 보이지도 바뀌지도 않는다")
    void accessControlAndIsolation() {
        Product product = fixtures.product(30_000, 5);
        assertThat(buyer.put("/api/wishes/" + product.id()).status()).isEqualTo(200);

        Browser otherBuyer = Browser.as(port, fixtures.member(Role.BUYER));
        assertThat(otherBuyer.get("/api/wishes/ids").data().path("productIds")).isEmpty();
        assertThat(otherBuyer.get("/api/wishes").data().path("items")).isEmpty();
        assertThat(otherBuyer.delete("/api/wishes/" + product.id()).status()).isEqualTo(200);
        assertThat(longList(buyer.get("/api/wishes/ids").data().path("productIds")))
                .containsExactly(product.id());

        assertThat(statuses(Browser.visit(port), product)).containsOnly(401);
        for (Role role : List.of(Role.COMPANY, Role.SHOWHOST, Role.ADMIN)) {
            assertThat(statuses(Browser.as(port, fixtures.member(role)), product))
                    .as("%s", role)
                    .containsOnly(403);
        }
    }

    @Test
    @DisplayName("T-354-7 탈퇴하면 찜 기록이 지워지고, 탈퇴한 회원의 잔류 세션 찜 요청도 401로 거절된다")
    void withdrawnMemberWishesAreErasedAndBlocked() {
        Product product = fixtures.product(30_000, 5);
        assertThat(buyer.put("/api/wishes/" + product.id()).status()).isEqualTo(200);
        assertThat(wishCount(buyerId)).isEqualTo(1);

        // 탈퇴 시 product_wishes가 함께 지워지고, 이후 모든 찜 API는 401이다.
        assertThat(
                        buyer.post(
                                        "/api/auth/me/withdrawal",
                                        Map.of("password", "only-for-this-test"))
                                .status())
                .isEqualTo(200);
        assertThat(wishCount(buyerId)).isZero();
        assertThat(statuses(buyer, product)).containsOnly(401);

        // 세션이 아직 남아 있는 상태에서 탈퇴 처리된 회원도 ActiveMembers 검사로 401 거절된다.
        long residualId = fixtures.member(Role.BUYER);
        Browser residual = Browser.as(port, residualId);
        jdbc.sql(
                        """
                        UPDATE members
                        SET email = NULL, nickname = NULL, password_hash = '!withdrawn', withdrawn_at = now()
                        WHERE id = :id
                        """)
                .param("id", residualId)
                .update();
        Answer rejected = residual.put("/api/wishes/" + product.id());
        assertThat(rejected.status()).isEqualTo(401);
        assertThat(rejected.errorCode()).isEqualTo("UNAUTHORIZED");
        assertThat(wishCount(residualId)).isZero();
    }

    private List<Integer> statuses(Browser browser, Product product) {
        String path = "/api/wishes/" + product.id();
        return List.of(
                browser.get("/api/wishes/ids").status(),
                browser.get("/api/wishes").status(),
                browser.put(path).status(),
                browser.delete(path).status());
    }

    private List<Long> seedWishes(long memberId, int count) {
        long companyId = fixtures.member(Role.COMPANY);
        List<Long> productIds =
                jdbc.sql(
                                """
                                INSERT INTO products (company_id, name, image_url, price, created_at)
                                SELECT :companyId, '시험 상품 ' || i, '/x.svg', 10000, now()
                                FROM generate_series(1, :count) AS i
                                RETURNING id
                                """)
                        .param("companyId", companyId)
                        .param("count", count)
                        .query(Long.class)
                        .list();
        jdbc.sql(
                        """
                        INSERT INTO product_options (product_id, stock)
                        SELECT id, 5 FROM unnest(:ids::bigint[]) AS id
                        """)
                .param("ids", productIds.toArray(Long[]::new))
                .update();
        jdbc.sql(
                        """
                        INSERT INTO product_wishes (member_id, product_id, wished_price, wished_at)
                        SELECT :memberId, id, 10000, now() FROM unnest(:ids::bigint[]) AS id
                        """)
                .param("memberId", memberId)
                .param("ids", productIds.toArray(Long[]::new))
                .update();
        return productIds;
    }

    private int wishCount(long memberId) {
        return jdbc.sql("SELECT count(*) FROM product_wishes WHERE member_id = :memberId")
                .param("memberId", memberId)
                .query(Integer.class)
                .single();
    }

    private void setWishedAt(long memberId, long productId, Instant at) {
        jdbc.sql(
                        """
                        UPDATE product_wishes SET wished_at = :at
                        WHERE member_id = :memberId AND product_id = :productId
                        """)
                .param("at", Timestamp.from(at))
                .param("memberId", memberId)
                .param("productId", productId)
                .update();
    }

    private static List<Long> longList(JsonNode array) {
        List<Long> ids = new ArrayList<>();
        for (JsonNode node : array) {
            ids.add(node.asLong());
        }
        return ids;
    }

    private static JsonNode findItem(JsonNode items, long productId) {
        for (JsonNode item : items) {
            if (item.path("productId").asLong() == productId) {
                return item;
            }
        }
        throw new AssertionError("찜 목록에 없음: " + productId);
    }
}
