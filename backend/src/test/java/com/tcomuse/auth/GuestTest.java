package com.tcomuse.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import com.tcomuse.notification.NotificationKind;
import com.tcomuse.notification.NotificationService;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.FakeToss;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import com.tcomuse.support.LiveSocket;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class GuestTest {

    private static final String START = "/api/auth/guest";
    private static final String WITHDRAWAL = "/api/auth/me/withdrawal";
    private static final String INFO = "/api/auth/me/optional-info";

    @LocalServerPort private int port;
    @Autowired private JdbcClient jdbc;
    @Autowired private DataSource dataSource;
    @Autowired private Fixtures fixtures;
    @Autowired private MemberRepository members;
    @Autowired private WithdrawalStore store;
    @Autowired private WithdrawalService withdrawals;
    @Autowired private GuestEraser eraser;
    @Autowired private PasswordEncoder encoder;
    @Autowired private FindByIndexNameSessionRepository<?> sessions;
    @Autowired private TransactionTemplate transaction;
    @Autowired private NotificationService notifications;

    @Test
    @DisplayName("T-485-1 약관과 나이만 확인하면 이메일 없는 소비자로 로그인되고, 24시간 뒤에 사라진다")
    void startsAsGuest() {
        Browser browser = newcomer();
        Instant before = Instant.now();

        Answer answer = start(browser);

        assertThat(answer.status()).isEqualTo(201);
        var me = answer.data();
        assertThat(me.path("email").isNull()).isTrue();
        assertThat(me.path("role").asText()).isEqualTo("BUYER");
        assertThat(me.path("nickname").asText())
                .matches("[가-힣]+ [가-힣]+ \\d{4}")
                .hasSizeLessThan(31);
        Instant expiresAt = Instant.parse(me.path("expiresAt").asText());
        assertThat(expiresAt)
                .isBetween(
                        before.plus(Duration.ofHours(24)).minusSeconds(1),
                        Instant.now().plus(Duration.ofHours(24)));
        assertThat(browser.get("/api/auth/me").data()).isEqualTo(me);
        long id = me.path("id").asLong();
        assertThat(
                        count(
                                "members WHERE id = "
                                        + id
                                        + " AND email IS NULL AND password_hash = '!'"
                                        + " AND terms_version = '"
                                        + SignupService.TERMS_VERSION
                                        + "' AND terms_agreed_at = created_at"
                                        + " AND expires_at = created_at + interval '24 hours'"))
                .isEqualTo(1);
        assertThat(idle(id)).containsExactly(Duration.ofHours(24));
    }

    @Test
    @DisplayName("T-485-1 보통 회원은 사라지는 때가 없고 유휴 시간은 12시간 그대로다")
    void membersAreUnchanged() {
        long id = fixtures.member(Role.BUYER);

        var me = Browser.as(port, id).get("/api/auth/me").data();

        assertThat(me.path("expiresAt").isNull()).isTrue();
        assertThat(me.path("email").asText()).isNotBlank();
        assertThat(idle(id)).containsExactly(Duration.ofHours(12));
    }

    @Test
    @DisplayName("T-485-2 약관과 만 14세를 확인하지 않으면 만들지 않는다")
    void needsAgreement() {
        long before = guests();
        for (Map<String, Object> wrong :
                List.<Map<String, Object>>of(
                        Map.of("over14", true),
                        Map.of("termsVersion", "", "over14", true),
                        Map.of("termsVersion", "2020-01-01", "over14", true),
                        Map.of("termsVersion", SignupService.TERMS_VERSION, "over14", false),
                        Map.of("termsVersion", SignupService.TERMS_VERSION))) {
            Browser browser = newcomer();
            Answer answer = browser.post(START, wrong);
            assertThat(answer.status()).as("%s", wrong).isEqualTo(400);
            assertThat(browser.get("/api/auth/me").status()).isEqualTo(401);
        }
        assertThat(guests()).isEqualTo(before);
    }

    @Test
    @DisplayName("T-485-3 로그인처럼 세션 번호와 CSRF 토큰이 새로 바뀐다")
    void rotatesSessionAndToken() {
        @SuppressWarnings("unchecked")
        SessionRepository<Session> repository = (SessionRepository<Session>) sessions;
        // 남이 심어 둔 세션 번호다.
        Session planted = repository.createSession();
        repository.save(planted);
        String cookie =
                Base64.getEncoder()
                        .encodeToString(planted.getId().getBytes(StandardCharsets.UTF_8));
        Browser victim = Browser.withCookie(port, "SESSION", cookie);
        String token = victim.csrf();

        Answer answer = start(victim);

        assertThat(answer.status()).isEqualTo(201);
        long id = answer.data().path("id").asLong();
        assertThat(sessions.findByPrincipalName(String.valueOf(id)).keySet())
                .hasSize(1)
                .doesNotContain(planted.getId());
        assertThat(Browser.withCookie(port, "SESSION", cookie).get("/api/auth/me").status())
                .isEqualTo(401);
        assertThat(victim.csrf()).isNotBlank().isNotEqualTo(token);
        assertThat(
                        victim.putWithOldCsrf(
                                        "/api/auth/me/nickname",
                                        Map.of("nickname", "옛 토큰 " + id),
                                        token)
                                .status())
                .isEqualTo(403);
        assertThat(victim.put("/api/auth/me/nickname", Map.of("nickname", "새 이름 " + id)).status())
                .isEqualTo(200);
    }

    @Test
    @DisplayName("T-485-4 이미 로그인한 브라우저에서 또 시작하면 거절하고 만들지 않는다")
    void refusesLoggedIn() {
        // 탭 두 개는 쿠키를 함께 쓴다.
        Browser tabs = newcomer();
        long id = start(tabs).data().path("id").asLong();
        long before = guests();

        Answer again = start(tabs);

        assertThat(again.status()).isEqualTo(409);
        assertThat(again.errorCode()).isEqualTo("INVALID_STATE");
        assertThat(tabs.get("/api/auth/me").data().path("id").asLong()).isEqualTo(id);
        assertThat(start(Browser.as(port, fixtures.member(Role.COMPANY))).errorCode())
                .isEqualTo("INVALID_STATE");
        assertThat(guests()).isEqualTo(before);
    }

    @Test
    @DisplayName("T-485-5 한 IP에서 10분에 200명까지이고, 실패한 것과 가입은 따로다")
    void limitsPerIp() {
        String ip = ip();
        for (int i = 0; i < 199; i++) {
            assertThat(start(Browser.visitFrom(port, ip)).status()).isEqualTo(201);
        }
        assertThat(Browser.visitFrom(port, ip).post(START, Map.of()).status()).isEqualTo(400);
        assertThat(start(Browser.visitFrom(port, ip)).status()).isEqualTo(201);

        Answer over = start(Browser.visitFrom(port, ip));

        assertThat(over.status()).isEqualTo(429);
        assertThat(over.errorCode()).isEqualTo("TOO_MANY_ATTEMPTS");
        assertThat(start(newcomer()).status()).isEqualTo(201);
        String name = "가입 " + UUID.randomUUID().toString().substring(0, 13);
        assertThat(
                        Browser.visitFrom(port, ip)
                                .post(
                                        "/api/auth/signup",
                                        Map.of(
                                                "email",
                                                UUID.randomUUID() + "@example.com",
                                                "password",
                                                "only-for-this-test",
                                                "nickname",
                                                name,
                                                "termsVersion",
                                                SignupService.TERMS_VERSION,
                                                "over14",
                                                true))
                                .status())
                .isEqualTo(201);
    }

    @Test
    @DisplayName("T-485-6 이메일도 비밀번호도 없어 로그인 화면으로는 들어올 수 없다")
    void cannotLogInWithPassword() {
        String nickname = start(newcomer()).data().path("nickname").asText();

        for (String email : List.of("", nickname, "null")) {
            assertThat(newcomer().tryLogin(email, "!").status()).isEqualTo(401);
        }
    }

    @Test
    @DisplayName("T-485-7 시간이 지나면 지우기 전이라도 새로 적지 못하고 401이다")
    void expiredCannotWrite() {
        Browser guest = newcomer();
        long id = start(guest).data().path("id").asLong();
        Product product = fixtures.product(90_000, 5);
        long broadcast = fixtures.liveBroadcast(Instant.now().minusSeconds(60)).getId();
        assertThat(guest.delivery()).isNotNull();
        var info = guest.post(INFO, Map.of("consent", OptionalInfoService.CONSENT_VERSION));
        assertThat(info.status()).isEqualTo(200);
        String consentedAt = guest.get(INFO).data().path("consentedAt").asText();
        Product kept = fixtures.product(90_000, 5);
        assertThat(guest.post("/api/cart", cart(kept)).status()).isEqualTo(200);
        LiveSocket socket = guest.connect();
        var notices = socket.listenNotices();

        expire(id);

        Map<String, Answer> answers = new HashMap<>();
        answers.put("좋아요", guest.put("/api/broadcasts/" + broadcast + "/like"));
        answers.put("담기", guest.post("/api/cart", cart(product)));
        answers.put("수량 바꾸기", guest.put("/api/cart/" + kept.optionId(), Map.of("quantity", 3)));
        answers.put("찜", guest.put("/api/wishes/" + product.id()));
        answers.put("배송지", guest.post("/api/addresses", Browser.fakeAddress("다른 곳")));
        answers.put("주문", guest.place(UUID.randomUUID(), buy(product)));
        answers.put("닉네임", guest.put("/api/auth/me/nickname", Map.of("nickname", "늦은 이름")));
        answers.put(
                "선택 정보 고치기",
                guest.put(INFO, Map.of("consentedAt", consentedAt, "birthYear", 2000)));
        guest.delete(INFO);
        answers.put(
                "선택 정보 동의",
                guest.post(INFO, Map.of("consent", OptionalInfoService.CONSENT_VERSION)));
        answers.forEach((what, answer) -> assertThat(answer.status()).as(what).isEqualTo(401));

        socket.send(
                "/pub/broadcasts/" + broadcast + "/chat",
                Map.of("clientId", UUID.randomUUID(), "body", "늦은 글"));
        var rejected = LiveSocket.next(notices);
        assertThat(rejected.path("type").asText()).isEqualTo("CHAT_REJECTED");
        assertThat(rejected.at("/data/code").asText()).isEqualTo("UNAUTHORIZED");
        notifications.send(NotificationKind.values()[0], broadcast, "알림", List.of(id));

        assertThat(count("broadcast_likes WHERE member_id = " + id)).isZero();
        assertThat(count("cart_items WHERE buyer_id = " + id)).isEqualTo(1);
        assertThat(count("cart_items WHERE buyer_id = " + id + " AND quantity = 1")).isEqualTo(1);
        // 빼는 것은 지우는 일이라 막지 않는다.
        assertThat(guest.delete("/api/cart/" + kept.optionId()).status()).isEqualTo(200);
        assertThat(count("cart_items WHERE buyer_id = " + id)).isZero();
        assertThat(count("product_wishes WHERE member_id = " + id)).isZero();
        assertThat(count("delivery_addresses WHERE member_id = " + id)).isEqualTo(1);
        assertThat(count("orders WHERE buyer_id = " + id)).isZero();
        assertThat(count("chat_messages WHERE member_id = " + id)).isZero();
        assertThat(count("notifications WHERE member_id = " + id)).isZero();
        assertThat(count("member_optional_info WHERE member_id = " + id)).isZero();
        // 읽기와 돈이 걸린 길은 남는다.
        assertThat(guest.get("/api/auth/me").status()).isEqualTo(200);
        assertThat(guest.get("/api/orders").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("T-485-8 시간이 지나도 시작한 결제의 승인, 그만두기, 주문 취소는 끝까지 되고 그 뒤에 지운다")
    void finishesMoneyAfterExpiry() {
        Browser guest = newcomer();
        long id = start(guest).data().path("id").asLong();
        Product product = fixtures.product(90_000, 5);
        long paid = guest.order(UUID.randomUUID(), buy(product)).data().path("orderId").asLong();
        UUID requestId = UUID.randomUUID();
        Answer confirming = guest.place(requestId, buy(product));
        Answer leaving = guest.place(UUID.randomUUID(), buy(product));

        expire(id);
        eraser.eraseExpired();

        assertThat(withdrawn(id)).isFalse();
        // 답을 못 받아 다시 보낸 주문에는 처음의 답을 준다.
        assertThat(guest.place(requestId, buy(product)).status()).isEqualTo(201);
        assertThat(
                        guest.pay(
                                        confirming,
                                        FakeToss.authenticate(
                                                Browser.paymentId(confirming), 90_000))
                                .status())
                .isEqualTo(200);
        assertThat(guest.abandon(leaving).status()).isEqualTo(200);
        assertThat(guest.cancelAll(paid).status()).isEqualTo(200);

        eraser.eraseExpired();

        assertThat(withdrawn(id)).isTrue();
        assertThat(count("orders WHERE buyer_id = " + id)).isEqualTo(3);
        assertThat(count("refunds WHERE order_id = " + paid + " AND refunded_at IS NOT NULL"))
                .isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"READY", "CONFIRMING", "REFUNDING", "REFUND_GIVEN_UP"})
    @DisplayName("T-485-9 끝나지 않은 결제나 환불이 있으면 건너뛰고, 뒤의 사람은 그대로 지운다")
    void skipsUnfinishedTrade(String state) {
        Browser busy = newcomer();
        long busyId = start(busy).data().path("id").asLong();
        Product product = fixtures.product(90_000, 5);
        if (state.startsWith("REFUND")) {
            long order =
                    busy.order(UUID.randomUUID(), buy(product)).data().path("orderId").asLong();
            assertThat(busy.cancelAll(order).status()).isEqualTo(200);
            jdbc.sql(
                            "UPDATE refunds SET refunded_at = NULL, failure = :failure,"
                                    + " next_ask_at = now() + interval '1 day' WHERE order_id = :id")
                    .param("failure", state.equals("REFUND_GIVEN_UP") ? "그만둠" : null)
                    .param("id", order)
                    .update();
        } else {
            assertThat(busy.place(UUID.randomUUID(), buy(product)).status()).isEqualTo(201);
            if (state.equals("CONFIRMING")) {
                jdbc.sql(
                                "UPDATE payments SET status = 'CONFIRMING', payment_key = :key,"
                                        + " asked_at = now() + interval '1 day' WHERE order_id IN"
                                        + " (SELECT id FROM orders WHERE buyer_id = :id)")
                        .param("key", UUID.randomUUID().toString())
                        .param("id", busyId)
                        .update();
            }
        }
        long idleId = start(newcomer()).data().path("id").asLong();
        expire(busyId);
        expire(idleId);

        eraser.eraseExpired();

        assertThat(withdrawn(busyId)).isFalse();
        assertThat(busy.get("/api/auth/me").status()).isEqualTo(200);
        assertThat(count("delivery_addresses WHERE member_id = " + busyId)).isEqualTo(1);
        assertThat(withdrawn(idleId)).isTrue();

        String orders = "(SELECT id FROM orders WHERE buyer_id = " + busyId + ")";
        jdbc.sql(
                        "UPDATE refunds SET refunded_at = now(), failure = NULL WHERE order_id IN "
                                + orders)
                .update();
        jdbc.sql(
                        "UPDATE payments SET status = 'FAILED', failure = '끝냄' WHERE status <> 'PAID'"
                                + " AND order_id IN "
                                + orders)
                .update();
        jdbc.sql(
                        "UPDATE orders SET status = 'UNPAID' WHERE status = 'PENDING' AND buyer_id = "
                                + busyId)
                .update();
        eraser.eraseExpired();
        assertThat(withdrawn(busyId)).isTrue();
    }

    @Test
    @DisplayName("T-485-10 시간이 지나면 탈퇴처럼 지우고 로그인과 웹소켓을 끊는다. 아직인 계정은 그대로다")
    void erasesLikeWithdrawal() throws Exception {
        Browser guest = newcomer();
        long id = start(guest).data().path("id").asLong();
        long young = start(newcomer()).data().path("id").asLong();
        Product product = fixtures.product(90_000, 5);
        guest.order(UUID.randomUUID(), buy(product));
        assertThat(guest.post("/api/cart", cart(product)).status()).isEqualTo(200);
        assertThat(guest.put("/api/wishes/" + product.id()).status()).isEqualTo(200);
        LiveSocket socket = guest.connect();
        socket.listenNotices();
        expire(id);

        eraser.eraseExpired();

        assertThat(withdrawn(id)).isTrue();
        assertThat(withdrawn(young)).isFalse();
        assertThat(count("members WHERE id = " + id + " AND email IS NULL AND nickname IS NULL"))
                .isEqualTo(1);
        assertThat(count("cart_items WHERE buyer_id = " + id)).isZero();
        assertThat(count("product_wishes WHERE member_id = " + id)).isZero();
        assertThat(count("delivery_addresses WHERE member_id = " + id)).isZero();
        assertThat(
                        count(
                                "order_deliveries WHERE order_id IN (SELECT id FROM orders"
                                        + " WHERE buyer_id = "
                                        + id
                                        + ")"))
                .isZero();
        assertThat(count("orders WHERE buyer_id = " + id)).isEqualTo(1);
        assertThat(sessions.findByPrincipalName(String.valueOf(id))).isEmpty();
        socket.closed.get(5, TimeUnit.SECONDS);
        assertThat(guest.get("/api/auth/me").status()).isEqualTo(401);
        assertThat(guest.post("/api/cart", cart(product)).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("T-485-11 지우는 일 둘이 겹쳐도 한 번만 지운다")
    void erasesOnce() throws Exception {
        long id = start(newcomer()).data().path("id").asLong();
        expire(id);

        try (ExecutorService threads = Executors.newFixedThreadPool(2);
                Connection holding = dataSource.getConnection()) {
            holding.setAutoCommit(false);
            run(holding, "SELECT id FROM members WHERE id = " + id + " FOR UPDATE");
            Callable<Boolean> erase = () -> withdrawals.eraseExpired(id);
            var first = threads.submit(erase);
            var second = threads.submit(erase);
            waitingForLock(2);
            holding.commit();

            assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
    }

    @Test
    @DisplayName("T-485-12 한 사람을 지우지 못해도 나머지는 지우고, 실패한 사람은 되돌아간다")
    void oneFailureDoesNotStopOthers() {
        long stuck = start(newcomer()).data().path("id").asLong();
        long next = start(newcomer()).data().path("id").asLong();
        expire(stuck);
        expire(next);
        FindByIndexNameSessionRepository<?> broken =
                mock(FindByIndexNameSessionRepository.class, delegatesTo(sessions));
        doThrow(new RedisConnectionFailureException("멈춤"))
                .when(broken)
                .findByPrincipalName(String.valueOf(stuck));
        var service =
                new WithdrawalService(
                        members,
                        store,
                        encoder,
                        new TestAccountProperties(List.of()),
                        mock(AttemptLimiter.class),
                        broken,
                        transaction);

        new GuestEraser(store, service).eraseExpired();

        assertThat(withdrawn(stuck)).isFalse();
        assertThat(withdrawn(next)).isTrue();
        eraser.eraseExpired();
        assertThat(withdrawn(stuck)).isTrue();
    }

    @Test
    @DisplayName("T-485-13 먼저 시작한 저장이 끝난 뒤에 지워, 지운 뒤에 남는 것이 없다")
    void erasingWaitsForWriters() throws Exception {
        long id = start(newcomer()).data().path("id").asLong();
        Product product = fixtures.product(90_000, 5);
        expire(id);

        try (ExecutorService threads = Executors.newSingleThreadExecutor();
                Connection writing = dataSource.getConnection()) {
            writing.setAutoCommit(false);
            run(
                    writing,
                    "SELECT id FROM members WHERE id = " + id + " FOR SHARE",
                    "INSERT INTO cart_items (buyer_id, option_id, quantity) VALUES ("
                            + id
                            + ", "
                            + product.optionId()
                            + ", 1)");
            Future<?> erasing = threads.submit(() -> eraser.eraseExpired());
            waitingForLock(1);
            writing.commit();
            erasing.get(10, TimeUnit.SECONDS);
        }
        assertThat(withdrawn(id)).isTrue();
        assertThat(count("cart_items WHERE buyer_id = " + id)).isZero();
    }

    @Test
    @DisplayName("T-485-14 임시 계정은 비밀번호 없이 탈퇴한다. 시간이 지났어도 된다")
    void guestsWithdrawWithoutPassword() {
        Browser guest = newcomer();
        long id = start(guest).data().path("id").asLong();
        Browser late = newcomer();
        long lateId = start(late).data().path("id").asLong();
        expire(lateId);

        assertThat(guest.post(WITHDRAWAL, Map.of()).status()).isEqualTo(200);
        assertThat(late.post(WITHDRAWAL, Map.of()).status()).isEqualTo(200);

        assertThat(withdrawn(id)).isTrue();
        assertThat(withdrawn(lateId)).isTrue();
        assertThat(guest.get("/api/auth/me").status()).isEqualTo(401);
    }

    @Test
    @DisplayName("T-485-14 결제 중인 임시 계정은 탈퇴하지 못한다")
    void guestsWaitForTradesToWithdraw() {
        Browser guest = newcomer();
        long id = start(guest).data().path("id").asLong();
        Answer placed = guest.place(UUID.randomUUID(), buy(fixtures.product(90_000, 5)));

        Answer refused = guest.post(WITHDRAWAL, Map.of());

        assertThat(refused.errorCode()).isEqualTo("INVALID_STATE");
        assertThat(withdrawn(id)).isFalse();
        // 결제를 기다리는 주문을 다른 시험에 남기지 않는다.
        assertThat(guest.abandon(placed).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("T-485-15 보통 회원은 비밀번호 없이는 탈퇴하지 못한다")
    void membersStillNeedPassword() {
        long id = fixtures.member(Role.BUYER);
        Browser member = Browser.as(port, id);

        for (Map<String, Object> body :
                List.<Map<String, Object>>of(
                        Map.of(), Map.of("guest", true), Map.of("password", ""))) {
            Answer answer = member.post(WITHDRAWAL, body);
            assertThat(answer.status()).as("%s", body).isEqualTo(400);
        }
        assertThat(withdrawn(id)).isFalse();
        assertThat(member.get("/api/auth/me").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("T-485-16 임시 계정은 비밀번호를 바꾸지 못하고, 틀린 횟수도 세지 않는다")
    void guestsHaveNoPassword() {
        Browser guest = newcomer();
        start(guest);

        // 세었다면 여섯 번째부터 429다.
        for (int i = 0; i < 6; i++) {
            Answer answer =
                    guest.put(
                            "/api/auth/me/password",
                            Map.of("currentPassword", "!", "newPassword", "new-password"));
            assertThat(answer.status()).isEqualTo(409);
            assertThat(answer.errorCode()).isEqualTo("INVALID_STATE");
        }
        assertThat(count("members WHERE expires_at IS NOT NULL AND password_hash <> '!'")).isZero();
    }

    @Test
    @DisplayName("T-485-17 남의 주문과 배송지는 안 보이고, 기업·쇼호스트·운영자 일은 거절한다")
    void seesOnlyOwn() {
        Browser owner = newcomer();
        start(owner);
        Map<String, Object> address = owner.delivery();
        long order =
                owner.order(UUID.randomUUID(), buy(fixtures.product(90_000, 5)))
                        .data()
                        .path("orderId")
                        .asLong();
        Browser other = newcomer();
        start(other);

        assertThat(other.get("/api/orders/" + order).status()).isEqualTo(404);
        assertThat(other.get("/api/orders").data().path("orders")).isEmpty();
        assertThat(other.get("/api/addresses").data().toString()).doesNotContain("시험 받는 곳");
        // 없는 배송지와 똑같이 답하고 지우지 않는다.
        other.delete("/api/addresses/" + address.get("addressId") + "?version=1");
        assertThat(count("delivery_addresses WHERE id = " + address.get("addressId"))).isEqualTo(1);
        for (String path :
                List.of(
                        "/api/products/mine",
                        "/api/seller/orders",
                        "/api/recruitments",
                        "/api/broadcasts/mine",
                        "/api/admin/speech-settings")) {
            assertThat(other.get(path).status()).as(path).isEqualTo(403);
        }
        assertThat(other.post("/api/broadcasts", Map.of()).status()).isEqualTo(403);
    }

    @Test
    @DisplayName("T-485-34 시간이 지났는데 결제가 남은 계정에서 또 시작하면 GUEST_EXPIRED이고 아무것도 바뀌지 않는다")
    void tellsExpired() {
        Browser guest = newcomer();
        long id = start(guest).data().path("id").asLong();
        Answer placed = guest.place(UUID.randomUUID(), buy(fixtures.product(90_000, 5)));
        expire(id);
        long before = guests();

        Answer again = start(guest);

        assertThat(again.status()).isEqualTo(409);
        assertThat(again.errorCode()).isEqualTo("GUEST_EXPIRED");
        assertThat(guests()).isEqualTo(before);
        assertThat(guest.get("/api/auth/me").data().path("id").asLong()).isEqualTo(id);
        assertThat(guest.abandon(placed).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("T-485-18 DB가 임시 계정의 모양을 지킨다")
    void databaseKeepsShape() {
        String insert =
                "INSERT INTO members (email, password_hash, nickname, role, created_at,"
                        + " terms_version, terms_agreed_at, expires_at) VALUES (%s, '!', '%s', '%s',"
                        + " now(), %s, %s, %s)";
        String name = "모양 " + UUID.randomUUID().toString().substring(0, 13);
        for (String wrong :
                List.of(
                        // 임시 계정에는 이메일이 없다.
                        insert.formatted(
                                "'shape@example.com'", name, "BUYER", "'v'", "now()", "now()"),
                        // 보통 회원에게는 이메일이 있다.
                        insert.formatted("NULL", name, "BUYER", "'v'", "now()", "NULL"),
                        // 소비자만이다.
                        insert.formatted("NULL", name, "COMPANY", "'v'", "now()", "now()"),
                        // 약관에 동의해야 한다.
                        insert.formatted("NULL", name, "BUYER", "NULL", "NULL", "now()"))) {
            assertThatThrownBy(() -> jdbc.sql(wrong).update())
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    private Browser newcomer() {
        return Browser.visitFrom(port, ip());
    }

    // 한 IP에서 만드는 수를 다른 시험과 나눠 쓰지 않게 곳마다 다른 IP로 한다.
    private static String ip() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return "2001:db8::%x:%x".formatted(random.nextInt(1, 65_536), random.nextInt(1, 65_536));
    }

    private static Answer start(Browser browser) {
        return browser.post(
                START, Map.of("termsVersion", SignupService.TERMS_VERSION, "over14", true));
    }

    private void expire(long id) {
        jdbc.sql("UPDATE members SET expires_at = now() - interval '1 second' WHERE id = :id")
                .param("id", id)
                .update();
    }

    private boolean withdrawn(long id) {
        return count("members WHERE id = " + id + " AND withdrawn_at IS NOT NULL") == 1;
    }

    private long guests() {
        return count("members WHERE expires_at IS NOT NULL");
    }

    private List<Duration> idle(long id) {
        List<Duration> found = new ArrayList<>();
        sessions.findByPrincipalName(String.valueOf(id))
                .values()
                .forEach(session -> found.add(session.getMaxInactiveInterval()));
        return found;
    }

    private long count(String from) {
        return jdbc.sql("SELECT count(*) FROM " + from).query(Long.class).single();
    }

    private void waitingForLock(int waiters) {
        for (int i = 0; i < 200; i++) {
            if (count("pg_stat_activity WHERE wait_event_type = 'Lock'") >= waiters) {
                return;
            }
            LiveSocket.pause(50);
        }
        throw new AssertionError("잠금을 기다리는 요청이 " + waiters + "개가 되지 않았다");
    }

    private static void run(Connection connection, String... statements) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            for (String sql : statements) {
                statement.execute(sql);
            }
        }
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

    private static Map<String, Object> cart(Product product) {
        return Map.of("optionId", product.optionId(), "quantity", 1);
    }
}
