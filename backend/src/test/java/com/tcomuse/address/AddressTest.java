package com.tcomuse.address;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.FakeToss;
import com.tcomuse.support.FakeToss.Accident;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class AddressTest {

    @LocalServerPort private int port;

    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private DataSource dataSource;

    private long buyerId;
    private Browser tabA;
    private Browser tabB;

    @BeforeEach
    void twoTabs() {
        buyerId = fixtures.member(Role.BUYER);
        tabA = Browser.as(port, buyerId);
        tabB = Browser.as(port, buyerId);
    }

    @Test
    @DisplayName("T-459-1 첫 주소가 기본이 되고, 기본을 옮기거나 지우면 하나만 남는다")
    void keepsOneDefault() {
        long first = add("첫째").data().path("id").asLong();
        long second = add("둘째").data().path("id").asLong();
        long third = add("셋째").data().path("id").asLong();

        assertThat(ids()).containsExactly(first, third, second);
        assertThat(tabA.put("/api/addresses/" + second + "/default").status()).isEqualTo(200);
        assertThat(ids()).containsExactly(second, third, first);
        // 기본만 옮긴 것은 내용이 바뀐 것이 아니다. 주문서에서 본 버전이 그대로 통해야 한다.
        assertThat(list().get(0).path("version").asInt()).isEqualTo(1);
        assertThat(defaults()).isEqualTo(1);

        assertThat(tabA.delete("/api/addresses/" + second + "?version=1").status()).isEqualTo(200);
        assertThat(ids()).containsExactly(third, first);
        assertThat(list().get(0).path("isDefault").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("T-459-3 똑같은 주소는 두 번 눌러도, 두 탭에서 함께 더해도 하나만 생긴다")
    void sameAddressOnce() throws Exception {
        Map<String, Object> body = Browser.fakeAddress("같은 사람");

        List<Answer> answers =
                together(
                        List.of(
                                () -> tabA.post("/api/addresses", body),
                                () -> tabB.post("/api/addresses", body)));
        Answer again = tabA.post("/api/addresses", body);

        assertThat(answers).allMatch(answer -> answer.status() == 201);
        assertThat(ids()).containsExactly(again.data().path("id").asLong());
        assertThat(answers.get(0).data().path("id")).isEqualTo(answers.get(1).data().path("id"));
    }

    @Test
    @DisplayName("T-459-4 9개일 때 두 탭이 함께 더해도 10개까지만 생긴다")
    void noMoreThanTen() throws Exception {
        for (int i = 0; i < 9; i++) {
            add("사람 " + i);
        }

        List<Answer> answers = together(List.of(() -> add(tabA, "열째 가"), () -> add(tabB, "열째 나")));

        assertThat(answers).extracting(Answer::status).containsExactlyInAnyOrder(201, 409);
        assertThat(answers)
                .filteredOn(answer -> answer.status() == 409)
                .extracting(Answer::errorCode)
                .containsExactly("ADDRESS_FULL");
        assertThat(ids()).hasSize(10);
    }

    @Test
    @DisplayName("T-459-5 두 탭이 함께 첫 주소를 더해도 기본은 하나다")
    void oneFirstDefault() throws Exception {
        for (int i = 0; i < 5; i++) {
            buyerId = fixtures.member(Role.BUYER);
            Browser one = Browser.as(port, buyerId);
            Browser two = Browser.as(port, buyerId);

            List<Answer> answers = together(List.of(() -> add(one, "먼저"), () -> add(two, "나중")));

            assertThat(answers).allMatch(answer -> answer.status() == 201);
            assertThat(defaults()).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("T-459-6 함께 고치면 먼저 저장한 것만 남고, 답을 못 받아 다시 보낸 것은 성공이다")
    void laterEditIsTold() throws Exception {
        long id = add("처음").data().path("id").asLong();

        List<Answer> answers =
                together(
                        List.of(
                                () -> change(tabA, id, "탭 A", 1),
                                () -> change(tabB, id, "탭 B", 1)));

        assertThat(answers).extracting(Answer::status).containsExactlyInAnyOrder(200, 409);
        assertThat(answers)
                .filteredOn(answer -> answer.status() == 409)
                .extracting(Answer::errorCode)
                .containsExactly("ADDRESS_CHANGED");
        String kept = list().get(0).path("recipient").asText();
        Answer resent = change(tabA, id, kept, 1);
        assertThat(resent.status()).isEqualTo(200);
        assertThat(resent.data().path("version").asInt()).isEqualTo(2);
        assertThat(tabA.delete("/api/addresses/" + id + "?version=1").errorCode())
                .isEqualTo("ADDRESS_CHANGED");
        assertThat(ids()).containsExactly(id);
        assertThat(tabA.delete("/api/addresses/" + id + "?version=2").status()).isEqualTo(200);
        assertThat(tabB.delete("/api/addresses/" + id + "?version=2").status()).isEqualTo(200);
        assertThat(ids()).isEmpty();
    }

    @Test
    @DisplayName("T-459-7 남의 배송지는 없는 것과 똑같이 답하고, 그것으로 주문하지 못한다")
    void othersAreNotThere() {
        Answer mine = add("내 것");
        long id = mine.data().path("id").asLong();
        Browser other = Browser.as(port, fixtures.member(Role.BUYER));
        Product product = fixtures.product(90_000, 5);

        assertThat(other.get("/api/addresses").data()).isEmpty();
        assertThat(change(other, id, "남이 고침", 1).status()).isEqualTo(404);
        assertThat(other.put("/api/addresses/" + id + "/default").status()).isEqualTo(404);
        assertThat(other.delete("/api/addresses/" + id + "?version=1").status()).isEqualTo(200);
        Answer stolen =
                other.post(
                        UUID.randomUUID(), "/api/orders", buy(product, Browser.deliveryOf(mine)));

        assertThat(stolen.errorCode()).isEqualTo("ADDRESS_CHANGED");
        assertThat(ids()).containsExactly(id);
        assertThat(list().get(0).path("recipient").asText()).isEqualTo("내 것");
        assertThat(fixtures.stock(product)).isEqualTo(5);
        assertThat(fixtures.orders(product)).isZero();
    }

    @Test
    @DisplayName("T-459-9 주문에는 그때의 받는 곳이 옮겨 적히고, 배송지를 고치거나 지워도 남는다")
    void copiesToOrder() {
        Answer saved = add("그때 사람");
        long id = saved.data().path("id").asLong();
        Product product = fixtures.product(90_000, 5);

        long orderId =
                orderId(tabA.order(UUID.randomUUID(), buy(product, Browser.deliveryOf(saved))));
        change(tabB, id, "바뀐 사람", 1);
        tabB.delete("/api/addresses/" + id + "?version=2");

        assertThat(delivered(orderId))
                .containsEntry("recipient", "그때 사람")
                .containsEntry("phone", "01000000000")
                .containsEntry("address", "시험시 가짜로 1")
                .containsEntry("detail", "101호")
                .containsEntry("address_id", id)
                .containsEntry("address_version", 1);
    }

    @Test
    @DisplayName("T-459-10 고치거나 지운 배송지를 보고 누르면 주문, 재고, 장바구니가 그대로다")
    void doesNotOrderUnseenAddress() {
        Answer saved = add("처음");
        long id = saved.data().path("id").asLong();
        Product product = fixtures.product(90_000, 5);
        tabA.post("/api/cart", Map.of("optionId", product.optionId(), "quantity", 1));
        Map<String, Object> body = new HashMap<>(buy(product, Browser.deliveryOf(saved)));
        body.put("fromCart", true);

        change(tabB, id, "바뀜", 1);
        Answer edited = tabA.post(UUID.randomUUID(), "/api/orders", body);
        tabB.delete("/api/addresses/" + id + "?version=2");
        Answer deleted = tabA.post(UUID.randomUUID(), "/api/orders", body);
        body.remove("delivery");
        Answer missing = tabA.post(UUID.randomUUID(), "/api/orders", body);

        assertThat(edited.errorCode()).isEqualTo("ADDRESS_CHANGED");
        assertThat(deleted.errorCode()).isEqualTo("ADDRESS_CHANGED");
        assertThat(missing.errorCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(fixtures.stock(product)).isEqualTo(5);
        assertThat(fixtures.orders(product)).isZero();
        assertThat(tabA.get("/api/cart").data().path("items")).hasSize(1);
    }

    @Test
    @DisplayName("T-459-11 같은 요청 번호는 배송지를 고치거나 지워도 처음의 답을 주고, 다른 받는 곳이면 거절한다")
    void replayComesBeforeAddress() {
        Answer saved = add("처음");
        long id = saved.data().path("id").asLong();
        Product product = fixtures.product(90_000, 5);
        UUID requestId = UUID.randomUUID();
        Map<String, Object> body = buy(product, Browser.deliveryOf(saved));
        Answer first = tabA.place(requestId, body);

        change(tabB, id, "바뀜", 1);
        Answer afterEdit = tabA.place(requestId, body);
        tabB.delete("/api/addresses/" + id + "?version=2");
        Answer afterDelete = tabA.place(requestId, body);
        Answer another =
                tabA.post(requestId, "/api/orders", buy(product, Browser.deliveryOf(add("다른 곳"))));

        assertThat(first.status()).isEqualTo(201);
        assertThat(afterEdit.data()).isEqualTo(first.data());
        assertThat(afterDelete.data()).isEqualTo(first.data());
        assertThat(another.errorCode()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
        assertThat(fixtures.orders(product)).isEqualTo(1);
        assertThat(delivered(orderId(first))).containsEntry("recipient", "처음");

        // 받는 곳이 없는 옛 주문은 견주지 않는다. 배포 전에 연 화면은 받는 곳 없이 다시 묻는다.
        jdbc.sql("DELETE FROM order_deliveries WHERE order_id = :id")
                .param("id", orderId(first))
                .update();
        assertThat(tabA.post(requestId, "/api/orders", body).data()).isEqualTo(first.data());
        Map<String, Object> old = new HashMap<>(body);
        old.remove("delivery");
        assertThat(tabA.post(requestId, "/api/orders", old).data()).isEqualTo(first.data());
    }

    @Test
    @DisplayName("T-459-12 창을 닫거나, 거절되거나, 시간이 지난 주문의 받는 곳은 지우고, 결제한 주문은 남긴다")
    void dropsUnpaid() {
        Product product = fixtures.product(90_000, 10);
        Answer closed = tabA.place(UUID.randomUUID(), buy(product));
        Answer rejected = tabA.place(UUID.randomUUID(), buy(product));
        Answer late = tabA.place(UUID.randomUUID(), buy(product));
        Answer paid = tabA.order(UUID.randomUUID(), buy(product));
        assertThat(count("order_deliveries", orderId(closed))).isEqualTo(1);

        tabA.abandon(closed);
        String key = FakeToss.authenticate(Browser.paymentId(rejected), 90_000);
        FakeToss.next(key, Accident.REJECTED);
        tabA.pay(rejected, key);
        jdbc.sql("UPDATE orders SET pay_until = now() - interval '1 second' WHERE id = :id")
                .param("id", orderId(late))
                .update();
        // 시간이 지난 뒤에 승인을 부탁하는 길로도 끝난다.
        tabA.pay(late, FakeToss.authenticate(Browser.paymentId(late), 90_000));

        for (Answer unpaid : List.of(closed, rejected, late)) {
            assertThat(count("order_deliveries", orderId(unpaid))).isZero();
        }
        assertThat(count("order_deliveries", orderId(paid))).isEqualTo(1);
    }

    @Test
    @DisplayName("T-459-13 탈퇴하면 저장한 배송지와 내 주문의 받는 곳이 지워지고 남의 것은 남는다")
    void withdrawalErases() {
        String email = UUID.randomUUID() + "@tcomuse.test";
        Browser mine = signup(email);
        long id = memberOf(email);
        Product product = fixtures.product(90_000, 5);
        long orderId = orderId(mine.order(UUID.randomUUID(), buy(product)));
        long others = orderId(tabA.order(UUID.randomUUID(), buy(product)));

        assertThat(withdraw(mine).status()).isEqualTo(200);

        assertThat(addresses(id)).isZero();
        assertThat(count("order_deliveries", orderId)).isZero();
        assertThat(count("order_deliveries", others)).isEqualTo(1);
        assertThat(addresses(buyerId)).isEqualTo(1);
    }

    @Test
    @DisplayName("T-459-14 탈퇴하는 중에 더한 배송지와 주문은 기다렸다가 아무것도 남기지 않는다")
    void waitsForWithdrawal() throws Exception {
        tabA.delivery();
        Product product = fixtures.product(90_000, 5);

        try (ExecutorService threads = Executors.newCachedThreadPool();
                Connection withdrawing = dataSource.getConnection()) {
            withdrawing.setAutoCommit(false);
            run(
                    withdrawing,
                    "SELECT id FROM members WHERE id = " + buyerId + " FOR UPDATE",
                    "DELETE FROM delivery_addresses WHERE member_id = " + buyerId,
                    "UPDATE members SET email = NULL, nickname = NULL, password_hash = '!',"
                            + " withdrawn_at = now() WHERE id = "
                            + buyerId);
            Future<Answer> adding = threads.submit(() -> add(tabB, "늦게 더함"));
            Future<Answer> ordering =
                    threads.submit(() -> tabA.place(UUID.randomUUID(), buy(product)));
            waitingForLock(2);
            withdrawing.commit();

            assertThat(adding.get(10, TimeUnit.SECONDS).status()).isEqualTo(401);
            assertThat(ordering.get(10, TimeUnit.SECONDS).status()).isEqualTo(401);
        }
        assertThat(addresses(buyerId)).isZero();
        assertThat(fixtures.orders(product)).isZero();
    }

    @Test
    @DisplayName("T-459-15 주문이 저장되는 동안의 고치기는 기다리고, 주문에는 누를 때 본 주소가 남는다")
    void editWaitsForOrder() throws Exception {
        Answer saved = add("본 사람");
        long id = saved.data().path("id").asLong();
        Product product = fixtures.product(90_000, 5);

        try (ExecutorService threads = Executors.newCachedThreadPool();
                Connection holding = dataSource.getConnection()) {
            holding.setAutoCommit(false);
            run(
                    holding,
                    "SELECT 1 FROM product_options WHERE id = %d FOR NO KEY UPDATE"
                            .formatted(product.optionId()));
            Future<Answer> ordering =
                    threads.submit(() ->
                            tabA.place(UUID.randomUUID(), buy(product, Browser.deliveryOf(saved))));
            waitingForLock(1);
            Future<Answer> editing = threads.submit(() -> change(tabB, id, "바뀐 사람", 1));
            waitingForLock(2);
            holding.commit();

            Answer ordered = ordering.get(10, TimeUnit.SECONDS);
            assertThat(ordered.status()).isEqualTo(201);
            assertThat(editing.get(10, TimeUnit.SECONDS).status()).isEqualTo(200);
            assertThat(delivered(orderId(ordered))).containsEntry("recipient", "본 사람");
        }
    }

    private Answer add(String recipient) {
        return add(tabA, recipient);
    }

    private static Answer add(Browser browser, String recipient) {
        return browser.post("/api/addresses", Browser.fakeAddress(recipient));
    }

    private static Answer change(Browser browser, long id, String recipient, int version) {
        Map<String, Object> body = new HashMap<>(Browser.fakeAddress(recipient));
        body.put("version", version);
        return browser.put("/api/addresses/" + id, body);
    }

    private JsonNode list() {
        return Browser.as(port, buyerId).get("/api/addresses").data();
    }

    private List<Long> ids() {
        List<Long> ids = new ArrayList<>();
        list().forEach(address -> ids.add(address.path("id").asLong()));
        return ids;
    }

    private long defaults() {
        return jdbc.sql(
                        "SELECT count(*) FROM delivery_addresses WHERE member_id = :id AND is_default")
                .param("id", buyerId)
                .query(Long.class)
                .single();
    }

    private long addresses(long memberId) {
        return jdbc.sql("SELECT count(*) FROM delivery_addresses WHERE member_id = :id")
                .param("id", memberId)
                .query(Long.class)
                .single();
    }

    private long count(String table, long orderId) {
        return jdbc.sql("SELECT count(*) FROM " + table + " WHERE order_id = :id")
                .param("id", orderId)
                .query(Long.class)
                .single();
    }

    private Map<String, Object> delivered(long orderId) {
        return jdbc.sql("SELECT * FROM order_deliveries WHERE order_id = :id")
                .param("id", orderId)
                .query()
                .singleRow();
    }

    private static long orderId(Answer placed) {
        assertThat(placed.status()).isEqualTo(201);
        return placed.data().path("orderId").asLong();
    }

    private static Map<String, Object> buy(Product product) {
        return Map.of(
                "items",
                List.of(
                        Map.of(
                                "optionId",
                                product.optionId(),
                                "quantity",
                                1,
                                "unitPrice",
                                product.price())));
    }

    private static Map<String, Object> buy(Product product, Map<String, Object> delivery) {
        Map<String, Object> body = new HashMap<>(buy(product));
        body.put("delivery", delivery);
        return body;
    }

    private Browser signup(String email) {
        Browser visitor =
                Browser.visitFrom(
                        port, "2001:db8::" + UUID.randomUUID().toString().substring(0, 4));
        Map<String, Object> body =
                Map.of(
                        "email",
                        email,
                        "password",
                        "only-for-this-test",
                        "nickname",
                        "배" + UUID.randomUUID().toString().substring(0, 8),
                        "termsVersion",
                        "2027-01-01",
                        "over14",
                        true);
        assertThat(visitor.post("/api/auth/signup", body).status()).isEqualTo(201);
        return Browser.login(port, email, "only-for-this-test");
    }

    private long memberOf(String email) {
        return jdbc.sql("SELECT id FROM members WHERE email = :email")
                .param("email", email)
                .query(Long.class)
                .single();
    }

    private static Answer withdraw(Browser browser) {
        return browser.post("/api/auth/me/withdrawal", Map.of("password", "only-for-this-test"));
    }

    private void waitingForLock(int waiters) throws InterruptedException {
        for (int i = 0; i < 200; i++) {
            if (jdbc.sql("SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock'")
                            .query(Long.class)
                            .single()
                    >= waiters) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("잠금을 기다리는 요청이 " + waiters + "개가 되지 않았다.");
    }

    private static void run(Connection connection, String... statements) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            for (String sql : statements) {
                statement.execute(sql);
            }
        }
    }

    private static List<Answer> together(List<Callable<Answer>> work) throws Exception {
        CyclicBarrier everyone = new CyclicBarrier(work.size());
        try (ExecutorService threads = Executors.newFixedThreadPool(work.size())) {
            var all =
                    work.stream()
                            .map(one ->
                                    threads.submit(() -> {
                                        everyone.await(10, TimeUnit.SECONDS);
                                        return one.call();
                                    }))
                            .toList();
            List<Answer> answers = new ArrayList<>();
            for (var one : all) {
                answers.add(one.get());
            }
            return answers;
        }
    }
}
