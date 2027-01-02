package com.tcomuse.product;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.FakeToss;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class ProductReviewActionsTest {
    private static final String ADMIN = "/api/admin/product-submissions/";
    private static final String REASON = "설명에 없는 상품이 사진에 있습니다.";
    private static final Map<String, Object> HOLD = change("HOLD", 0);

    @LocalServerPort int port;
    @Autowired Fixtures fixtures;
    @Autowired JdbcClient jdbc;
    @Autowired TransactionTemplate transaction;
    @Autowired ProductReviewActions actions;
    Browser admin;
    Browser buyer;
    Browser company;
    Product product;
    long id;
    long reviewer;
    String path;

    @BeforeEach
    void setup() {
        reviewer = fixtures.member(Role.ADMIN);
        admin = Browser.as(port, reviewer);
        buyer = Browser.as(port, fixtures.member(Role.BUYER));
        product = fixtures.searchable("패딩", "노란색", 5000, 4);
        company = Browser.as(port, product.companyId());
        id =
                jdbc.sql(
                                """
                                INSERT INTO product_submissions(company_id, request_id, name, fingerprint, verdict, status, product_id, decided_at)
                                VALUES (:seller, gen_random_uuid(), '시험 상품', 'test', 'MATCH', 'APPROVED', :product, now())
                                RETURNING id
                                """)
                        .param("seller", product.companyId())
                        .param("product", product.id())
                        .query(Long.class)
                        .single();
        path = ADMIN + id + "/actions";
    }

    private static Map<String, Object> change(String decision, long last) {
        if (decision.equals("HOLD"))
            return Map.of(
                    "category",
                    "IMAGE_MISMATCH",
                    "decision",
                    decision,
                    "reason",
                    "  " + REASON + "  ",
                    "lastActionId",
                    last);
        return Map.of("decision", decision, "reason", "구성품 대조 완료", "lastActionId", last);
    }

    @Test
    @DisplayName("T-462-1 검수 전 상품도 공개 목록에서 찾아 판매를 중지하고 사유와 이력을 남겨 복구한다")
    void legacyProduct() {
        var old = fixtures.searchable("구형 코트", "파랑", 5000, 7);
        var seller = Browser.as(port, old.companyId());
        String route = "/api/admin/products/" + old.id();
        String list = ADMIN + "history?status=PUBLISHED&q=" + old.id();
        var items = admin.get(list).data().path("items");
        assertThat(items)
                .anyMatch(item ->
                        item.path("productId").asLong() == old.id()
                                && item.path("id").isNull()
                                && item.path("verdict").isNull());
        assertThat(admin.get(route).status()).isEqualTo(200);
        assertThat(buyer.get(route).status()).isEqualTo(403);
        assertThat(seller.post(route + "/actions", HOLD).status()).isEqualTo(403);
        assertThat(admin.post(route + "/actions", HOLD).status()).isEqualTo(200);
        assertThat(admin.post(route + "/actions", HOLD).status()).isEqualTo(409);
        assertThat(admin.get(list).data().path("items"))
                .noneMatch(item -> item.path("productId").asLong() == old.id());
        assertThat(buyer.get("/api/products/" + old.id()).status()).isEqualTo(404);
        assertThat(buyer.place(UUID.randomUUID(), order(old)).status()).isEqualTo(404);
        assertThat(fixtures.stock(old)).isEqualTo(7);
        assertThat(seller.get("/api/products/mine/submissions").data().path("submissions"))
                .anyMatch(item ->
                        item.path("productId").asLong() == old.id()
                                && item.path("reason").asText().equals(REASON));
        var held = admin.get(ADMIN + "history?status=HELD&q=" + old.id()).data().at("/items/0");
        assertThat(held.path("productId").asLong()).isEqualTo(old.id());
        long last = held.at("/lastAction/id").asLong();
        assertThat(admin.post(route + "/actions", change("RESTORE", last)).status()).isEqualTo(200);
        assertThat(buyer.get("/api/products/" + old.id()).status()).isEqualTo(200);
        assertThat(buyer.place(UUID.randomUUID(), order(old)).status()).isEqualTo(201);
        assertThat(admin.get(route + "/actions").data().path("items")).hasSize(2);
    }

    @Autowired ProductImages images;
    private static final byte[] JPEG = {(byte) 255, (byte) 216, (byte) 255, 0};
    private static final String MINE = "/api/products/mine/submissions";

    private Browser.Answer appeal(Browser actor, long action, List<byte[]> photos) {
        return actor.postWithFiles(
                UUID.randomUUID(),
                "/api/products/mine/holds/" + action + "/appeal",
                "appeal",
                Map.of("explanation", "같은 상품의 뒷면입니다."),
                "images",
                photos);
    }

    @Test
    @DisplayName("T-476-1 운영자는 중지 분류와 상세 사유를 적고 해당 기업만 소명을 접수한다")
    void holdOwner() {
        assertThat(
                        admin.post(
                                        path,
                                        Map.of(
                                                "decision",
                                                "HOLD",
                                                "lastActionId",
                                                0,
                                                "reason",
                                                REASON))
                                .status())
                .isEqualTo(400);
        assertThat(
                        admin.post(
                                        path,
                                        Map.of(
                                                "decision",
                                                "HOLD",
                                                "lastActionId",
                                                0,
                                                "reason",
                                                REASON,
                                                "category",
                                                "INVALID"))
                                .status())
                .isEqualTo(400);
        long last = hold();
        var receipt = company.get(MINE).data().at("/submissions/0");
        assertThat(receipt.path("category").asText()).isEqualTo("IMAGE_MISMATCH");
        assertThat(receipt.path("holdActionId").asLong()).isEqualTo(last);
        assertThat(
                        appeal(Browser.as(port, fixtures.member(Role.COMPANY)), last, List.of())
                                .status())
                .isEqualTo(404);
        assertThat(appeal(buyer, last, List.of()).status()).isEqualTo(403);
        assertThat(appeal(company, last, List.of(JPEG, JPEG, JPEG, JPEG)).status()).isEqualTo(400);
        assertThat(appeal(company, last, List.of(new byte[] {0, 1})).status()).isEqualTo(400);
        assertThat(appeal(company, last, List.of(JPEG, JPEG, JPEG)).status()).isEqualTo(202);
        assertThat(appeal(company, last, List.of()).status()).isEqualTo(409);
        assertThat(admin.post(path, change("RESTORE", last)).status()).isEqualTo(409);
        assertThat(buyer.get("/api/products/" + product.id()).status()).isEqualTo(404);
        var item =
                admin.get(ADMIN + "history?status=HELD&page=1&q=" + product.id())
                        .data()
                        .at("/items/0/lastAction");
        assertThat(item.at("/appeal/photoCount").asInt()).isEqualTo(3);
        assertThat(item.at("/appeal/explanation").asText()).isEqualTo("같은 상품의 뒷면입니다.");
        assertThat(company.get(MINE).data().at("/submissions/0/holdAppealStatus").asText())
                .isEqualTo("PENDING");
    }

    @Test
    @DisplayName("T-476-2 증빙은 대기 중 운영자만 확인하고 중지 유지 후 삭제한다")
    void privateEvidence() {
        long last = hold();
        assertThat(appeal(company, last, List.of(JPEG)).status()).isEqualTo(202);
        String image = "/api/admin/product-holds/" + last + "/images/0";
        UUID stored = actions.evidence(last, 0);
        assertThat(company.get(image).status()).isEqualTo(403);
        assertThat(buyer.get("/api/products/images/" + stored).status()).isEqualTo(404);
        assertThat(admin.get(image).status()).isEqualTo(200);
        assertThat(admin.get(image + "1").status()).isEqualTo(404);
        assertThat(company.post(path, change("LIFT", last)).status()).isEqualTo(403);
        assertThat(admin.post(path, change("KEEP", last)).status()).isEqualTo(200);
        assertThat(admin.post(path, change("LIFT", last)).status()).isEqualTo(409);
        assertThat(images.find(ProductFile.photo(stored))).isEmpty();
        assertThat(admin.get(image).status()).isEqualTo(404);
        var receipt = company.get(MINE).data().at("/submissions/0");
        assertThat(receipt.path("holdAppealStatus").asText()).isEqualTo("KEPT");
        assertThat(receipt.path("holdAppealReason").asText()).isEqualTo("구성품 대조 완료");
        assertThat(appeal(company, last, List.of()).status()).isEqualTo(409);
        assertThat(buyer.get("/api/products/" + product.id()).status()).isEqualTo(404);
    }

    @Test
    @DisplayName("T-476-3 기존 미분류 상품도 소명하고 재개하면 같은 번호와 재고를 유지한다")
    void legacyAppeal() {
        var old = fixtures.searchable("린넨 반팔 셔츠", "파랑", 5000, 7);
        var owner = Browser.as(port, old.companyId());
        String route = "/api/admin/products/" + old.id() + "/actions";
        assertThat(admin.post(route, HOLD).status()).isEqualTo(200);
        long last = actions.history(old.id(), null).items().getFirst().id();
        jdbc.sql("UPDATE product_review_actions SET category=NULL WHERE id=:id")
                .param("id", last)
                .update();
        assertThat(owner.get(MINE).data().at("/submissions/0/holdActionId").asLong())
                .isEqualTo(last);
        assertThat(appeal(owner, last, List.of(JPEG)).status()).isEqualTo(202);
        UUID stored = actions.evidence(last, 0);
        assertThat(admin.post(route, change("LIFT", last)).status()).isEqualTo(200);
        assertThat(images.find(ProductFile.photo(stored))).isEmpty();
        assertThat(appeal(owner, last, List.of()).status()).isEqualTo(409);
        assertThat(buyer.get("/api/products/" + old.id()).status()).isEqualTo(200);
        assertThat(fixtures.stock(old)).isEqualTo(7);
        assertThat(owner.get(MINE).data().at("/submissions/0/holdAppealStatus").asText())
                .isEqualTo("RESTORED");
        var restored = actions.history(old.id(), null).items().getFirst();
        assertThat(admin.post(route, change("HOLD", restored.id())).status()).isEqualTo(200);
        long next = actions.history(old.id(), null).items().getFirst().id();
        assertThat(appeal(owner, last, List.of()).status()).isEqualTo(409);
        assertThat(appeal(owner, next, List.of()).status()).isEqualTo(202);
        assertThat(admin.get(route).data().at("/items/2/appeal/status").asText())
                .isEqualTo("RESTORED");
    }

    @Test
    @DisplayName("T-476-4 두 탭의 소명과 두 운영자의 재심사 결정은 각각 한 번만 처리한다")
    void holdRace() throws Exception {
        long last = hold();
        var other = Browser.as(port, fixtures.member(Role.ADMIN));
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> appeal(company, last, List.of()).status());
            var b = pool.submit(() -> appeal(company, last, List.of()).status());
            assertThat(List.of(a.get(), b.get())).containsExactlyInAnyOrder(202, 409);
            var first = pool.submit(() -> admin.post(path, change("LIFT", last)).status());
            var second = pool.submit(() -> other.post(path, change("KEEP", last)).status());
            assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(200, 409);
            assertThat(buyer.get("/api/products/" + product.id()).status())
                    .isEqualTo(first.get() == 200 ? 200 : 404);
        }
    }

    private long hold() {
        assertThat(admin.post(path, HOLD).status()).isEqualTo(200);
        var held = admin.get(ADMIN + "history?status=HELD&q=%23" + id).data().at("/items/0");
        assertThat(held.path("reviewer").isNull()).isTrue();
        assertThat(held.at("/lastAction/reason").asText()).isEqualTo(REASON);
        assertThat(held.at("/lastAction/reviewer").asText())
                .isEqualTo(Fixtures.nicknameOf(reviewer));
        return held.at("/lastAction/id").asLong();
    }

    @Test
    @DisplayName("T-427-2 판매자와 구매자는 중지할 수 없고 잘못된 조치도 거절한다")
    void access() {
        assertThat(Browser.visit(port).post(path, HOLD).status()).isEqualTo(401);
        for (var other :
                List.of(buyer, company, Browser.as(port, fixtures.member(Role.SHOWHOST)))) {
            assertThat(other.get(path).status()).isEqualTo(403);
            assertThat(other.post(path, HOLD).status()).isEqualTo(403);
        }
        assertThat(admin.post(ADMIN + "0/actions", HOLD).status()).isEqualTo(404);
        assertThat(admin.post(path, change("RESTORE", 0)).status()).isEqualTo(409);
        assertThat(admin.post(path, change("APPROVE", 0)).status()).isEqualTo(400);
        assertThat(admin.post(path, change("HOLD", -1)).status()).isEqualTo(400);
        for (String reason : List.of(" ", "긴".repeat(301), "가\0나"))
            assertThat(
                            admin.post(
                                            path,
                                            Map.of(
                                                    "decision",
                                                    "HOLD",
                                                    "category",
                                                    "OTHER",
                                                    "reason",
                                                    reason,
                                                    "lastActionId",
                                                    0))
                                    .status())
                    .isEqualTo(400);
        assertThat(admin.post(path, Map.of("decision", "HOLD", "reason", REASON)).status())
                .isEqualTo(400);
        assertThat(admin.get(path).data().path("items")).isEmpty();
    }

    @Test
    @DisplayName("T-427-3 두 운영자 중 한 명만 중지하고 재승인하면 오래된 요청을 막는다")
    void concurrent() throws Exception {
        var second = fixtures.member(Role.ADMIN);
        var other = Browser.as(port, second);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> admin.post(path, HOLD).status());
            var b = pool.submit(() -> other.post(path, HOLD).status());
            assertThat(List.of(a.get(), b.get())).containsExactlyInAnyOrder(200, 409);
        }
        var held = admin.get(path).data().path("items");
        assertThat(held).hasSize(1);
        long latest = held.at("/0/id").asLong();
        assertThat(admin.post(path, change("RESTORE", 0)).status()).isEqualTo(409);
        assertThat(other.post(path, change("RESTORE", latest)).status()).isEqualTo(200);
        assertThat(admin.post(path, HOLD).status()).isEqualTo(409);
        var rows = admin.get(path).data().path("items");
        assertThat(rows).hasSize(2);
        assertThat(rows.at("/0/decision").asText()).isEqualTo("RESTORE");
        assertThat(rows.at("/0/reviewer").asText()).isEqualTo(Fixtures.nicknameOf(second));
        assertThat(rows.at("/1/reason").asText()).isEqualTo(REASON);
        assertThat(
                        admin.get(ADMIN + "history?status=AI&q=%23" + id)
                                .data()
                                .at("/items/0/lastAction"))
                .isEqualTo(rows.get(0));
        assertThat(company.get("/api/products/mine/submissions").data().path("submissions"))
                .isEmpty();
    }

    @Test
    @DisplayName("T-427-1 승인 후 조치가 스무 건을 넘어도 최초 사유를 다시 확인한다")
    void olderActions() {
        long last = 0;
        for (int i = 0; i < 21; i++) {
            actions.change(
                    product.id(),
                    reviewer,
                    i % 2 == 0 ? "HOLD" : "RESTORE",
                    i % 2 == 0 ? "OTHER" : null,
                    "확인 " + i,
                    last);
            last = actions.history(product.id(), null).items().getFirst().id();
        }
        var first = admin.get(path).data();
        assertThat(first.path("items")).hasSize(20);
        assertThat(first.at("/items/0/reason").asText()).isEqualTo("확인 20");
        assertThat(first.at("/items/19/reason").asText()).isEqualTo("확인 1");
        var second = admin.get(path + "?before=" + first.path("nextBefore").asLong()).data();
        assertThat(second.path("items")).hasSize(1);
        assertThat(second.at("/items/0/reason").asText()).isEqualTo("확인 0");
        assertThat(second.path("nextBefore").isNull()).isTrue();
    }

    private Map<String, ?> order() {
        return order(product);
    }

    private Map<String, ?> order(Product item) {
        return Map.of(
                "items",
                List.of(
                        Map.of(
                                "optionId",
                                item.optionId(),
                                "quantity",
                                1,
                                "unitPrice",
                                item.price())));
    }

    @Test
    @DisplayName("T-427-4 중지 전 주문은 결제와 취소가 되지만 재고가 돌아와도 재승인 전에는 팔리지 않는다")
    void orderAndCancel() {
        var cart = Map.of("optionId", product.optionId(), "quantity", 1);
        assertThat(buyer.post("/api/cart", cart).status()).isEqualTo(200);
        UUID key = UUID.randomUUID();
        var placed = buyer.place(key, order());
        assertThat(placed.status()).isEqualTo(201);
        long last = hold();
        assertThat(fixtures.stock(product)).isEqualTo(3);
        assertThat(buyer.place(key, order()).status()).isEqualTo(201);
        assertThat(buyer.get("/api/cart").data().path("items")).isEmpty();
        assertThat(buyer.post("/api/cart", cart).status()).isEqualTo(404);
        assertThat(buyer.put("/api/cart/" + product.optionId(), Map.of("quantity", 2)).status())
                .isEqualTo(404);
        var paid =
                buyer.pay(
                        placed, FakeToss.authenticate(Browser.paymentId(placed), product.price()));
        assertThat(paid.status()).isEqualTo(200);
        assertThat(buyer.cancelAll(placed.data().path("orderId").asLong()).status()).isEqualTo(200);
        assertThat(fixtures.stock(product)).isEqualTo(4);
        assertThat(buyer.place(UUID.randomUUID(), order()).status()).isEqualTo(404);
        assertThat(fixtures.orders(product)).isOne();
        assertThat(admin.post(path, change("RESTORE", last)).status()).isEqualTo(200);
        assertThat(buyer.get("/api/cart").data().path("items")).hasSize(1);
        assertThat(buyer.place(UUID.randomUUID(), order()).status()).isEqualTo(201);
    }

    @Test
    @DisplayName("T-427-4 중지 커밋을 기다리던 주문은 공개 상태를 다시 확인한다")
    void orderWaitsForHold() throws Exception {
        try (var pool = Executors.newSingleThreadExecutor()) {
            var result =
                    transaction.execute(tx -> {
                        actions.change(product.id(), reviewer, "HOLD", "OTHER", REASON, 0);
                        var attempt = pool.submit(() -> buyer.place(UUID.randomUUID(), order()));
                        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
                        while (System.nanoTime() < deadline && !attempt.isDone()) {
                            if (jdbc.sql(
                                            """
                                            SELECT EXISTS(SELECT 1 FROM pg_stat_activity
                                                WHERE pg_backend_pid() = ANY(pg_blocking_pids(pid)))
                                            """)
                                    .query(Boolean.class)
                                    .single()) return attempt;
                            java.util.concurrent.locks.LockSupport.parkNanos(
                                    TimeUnit.MILLISECONDS.toNanos(20));
                        }
                        throw new AssertionError("신규 주문이 판매 중지를 기다리지 않았습니다.");
                    });
            assertThat(result.get(6, TimeUnit.SECONDS).status()).isEqualTo(404);
            assertThat(fixtures.stock(product)).isEqualTo(4);
            assertThat(fixtures.orders(product)).isZero();
        }
    }

    @Test
    @DisplayName("T-427-5 판매 중지는 목록·검색·프로필·방송에 반영되고 상품을 새로 편성할 수 없다")
    void visibility() {
        long show = fixtures.liveBroadcast(Instant.now(), product).getId();
        String live = "/api/broadcasts/" + show;
        String profile = "/api/profiles/" + product.companyId();
        String search = "/api/search?q=패딩";
        assertThat(buyer.get(live).data().path("products")).hasSize(1);
        assertThat(buyer.get(profile).data().path("products")).hasSize(1);
        assertThat(buyer.get(search).data().path("products"))
                .extracting(row -> row.path("id").asLong())
                .contains(product.id());
        hold();
        for (String sort : List.of("NEWEST", "TRENDING", "POPULAR", "PRICE_LOW", "PRICE_HIGH"))
            assertThat(buyer.get("/api/products?sort=" + sort).data().path("products"))
                    .extracting(row -> row.path("id").asLong())
                    .doesNotContain(product.id());
        for (String url : List.of(live, profile, search)) {
            var response = buyer.get(url);
            assertThat(response.status()).isEqualTo(200);
            assertThat(response.data().path("products"))
                    .extracting(row -> row.path("id").asLong())
                    .doesNotContain(product.id());
        }
        assertThat(company.get("/api/products/mine/" + product.id()).status()).isEqualTo(404);
        assertThat(
                        company.post(
                                        "/api/broadcasts",
                                        Map.of(
                                                "hostId",
                                                product.companyId(),
                                                "productIds",
                                                List.of(product.id()),
                                                "title",
                                                "특별전"))
                                .status())
                .isEqualTo(404);
        assertThat(
                        company.post(
                                        UUID.randomUUID(),
                                        "/api/recruitments",
                                        recruitment(product.id()))
                                .status())
                .isEqualTo(404);
    }

    @Test
    @DisplayName("T-427-5 모집 글의 마지막 상품을 중지해도 같은 요청은 같은 글을 돌려주고 공개 상품만 보여 준다")
    void retryRecruitmentAfterHold() {
        String url = "/api/recruitments";
        UUID key = UUID.randomUUID();
        var request = recruitment(product.id());
        var posted = company.post(key, url, request);
        assertThat(posted.status()).isEqualTo(201);
        assertThat(posted.data().path("products")).hasSize(1);
        long original = posted.data().path("id").asLong();
        long other = fixtures.product(product.companyId(), 1000, 3).id();
        UUID pairKey = UUID.randomUUID();
        var pair = recruitment(product.id(), other);
        assertThat(company.post(pairKey, url, pair).status()).isEqualTo(201);

        long action = hold();
        var mine = company.get(url + "/mine").data();
        assertThat(mine).hasSize(2);
        assertThat(mine.at("/1/id").asLong()).isEqualTo(original);
        assertThat(mine.at("/1/products").isArray()).isTrue();
        assertThat(mine.at("/1/products")).isEmpty();
        var retry = company.post(key, url, request);
        assertThat(retry.status()).isEqualTo(201);
        assertThat(retry.data().path("id").asLong()).isEqualTo(original);
        assertThat(retry.data().path("products")).isEmpty();
        var partial = company.post(pairKey, url, pair);
        assertThat(partial.status()).isEqualTo(201);
        assertThat(partial.data().path("products")).hasSize(1);
        assertThat(partial.data().at("/products/0/id").asLong()).isEqualTo(other);
        var changed = new java.util.HashMap<>(pair);
        changed.put("productIds", List.of(other));
        assertThat(company.post(pairKey, url, changed).status()).isEqualTo(409);
        changed.put("productIds", List.of(other, product.id()));
        assertThat(company.post(pairKey, url, changed).status()).isEqualTo(409);

        assertThat(admin.post(path, change("RESTORE", action)).status()).isEqualTo(200);
        assertThat(company.post(pairKey, url, pair).data().path("products"))
                .extracting(row -> row.path("id").asLong())
                .containsExactly(product.id(), other);
    }

    private Map<String, Object> recruitment(long... ids) {
        return Map.of(
                "broadcastOn",
                LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(7).toString(),
                "pay",
                300000,
                "description",
                "상품 소개",
                "productIds",
                ids,
                "applyUntil",
                Instant.now().plus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS).toString());
    }
}
