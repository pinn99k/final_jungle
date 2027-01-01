package com.tcomuse.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.notification.NotificationKind;
import com.tcomuse.notification.NotificationService;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.FakeToss;
import com.tcomuse.support.FakeToss.Accident;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import com.tcomuse.support.LiveSocket;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.Year;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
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
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class WithdrawalTest {

    private static final String PATH = "/api/auth/me/withdrawal";
    private static final String INFO = "/api/auth/me/optional-info";
    private static final String PASSWORD = "only-for-signup";
    private static final int THIS_YEAR = Year.now(ZoneId.of("Asia/Seoul")).getValue();

    @LocalServerPort private int port;
    @Autowired private JdbcClient jdbc;
    @Autowired private DataSource dataSource;
    @Autowired private Fixtures fixtures;
    @Autowired private MemberRepository members;
    @Autowired private WithdrawalStore store;
    @Autowired private PasswordEncoder encoder;
    @Autowired private FindByIndexNameSessionRepository<?> sessions;
    @Autowired private TransactionTemplate transaction;
    @Autowired private NotificationService notifications;

    private final String email = "leave-" + UUID.randomUUID() + "@example.com";
    private final String nickname = "손님" + UUID.randomUUID().toString().substring(0, 13);

    @Test
    @DisplayName("T-435-1 약관과 만 14세를 확인해야 가입되고, 동의한 버전과 시각이 남는다")
    void signupNeedsAgreement() {
        Map<String, Object> none = signupBody();
        none.remove("termsVersion");
        Map<String, Object> old = signupBody();
        old.put("termsVersion", "2020-01-01");
        Map<String, Object> young = signupBody();
        young.put("over14", false);
        Map<String, Object> silent = signupBody();
        silent.remove("over14");

        Map<String, Object> unchecked = signupBody();
        unchecked.put("termsVersion", "");

        // 버전을 아예 보내지 않는 것은 배포 전에 연 화면뿐이라 새로 고치라고 알린다.
        assertThat(message(newcomer().post("/api/auth/signup", none))).contains("새로 고친 뒤");
        assertThat(message(newcomer().post("/api/auth/signup", unchecked)))
                .isEqualTo("이용약관에 동의해 주세요.");

        for (var wrong : List.of(none, unchecked, old, young, silent)) {
            Answer answer = newcomer().post("/api/auth/signup", wrong);
            assertThat(answer.status()).isEqualTo(400);
            assertThat(answer.errorCode()).isEqualTo("VALIDATION_ERROR");
        }
        assertThat(count("members WHERE email = '" + email + "'")).isZero();

        Instant before = Instant.now().minusSeconds(60);
        signup();

        var saved =
                jdbc.sql(
                                "SELECT terms_version, terms_agreed_at = created_at AS same, terms_agreed_at"
                                        + " FROM members WHERE email = :email")
                        .param("email", email)
                        .query()
                        .singleRow();
        assertThat(saved.get("terms_version")).isEqualTo(SignupService.TERMS_VERSION);
        assertThat(saved.get("same")).isEqualTo(true);
        assertThat(((java.sql.Timestamp) saved.get("terms_agreed_at")).toInstant()).isAfter(before);
        // 미리 만든 회원에게는 동의한 기록이 없다.
        assertThat(
                        count(
                                "members WHERE id = "
                                        + fixtures.member(Role.BUYER)
                                        + " AND terms_version IS NULL AND terms_agreed_at IS NULL"))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("T-435-2 올해 14세가 되지 않는 출생연도는 가입할 때도 내 정보에서도 받지 않는다")
    void rejectsUnderFourteen() {
        Map<String, Object> young = signupBody();
        young.put("optionalInfo", info(THIS_YEAR - 13));
        assertThat(newcomer().post("/api/auth/signup", young).status()).isEqualTo(400);

        Map<String, Object> fourteen = signupBody();
        fourteen.put("optionalInfo", info(THIS_YEAR - 14));
        assertThat(newcomer().post("/api/auth/signup", fourteen).status()).isEqualTo(201);

        Browser mine = Browser.login(port, email, PASSWORD);
        Map<String, Object> edit = new HashMap<>();
        edit.put("consentedAt", mine.get(INFO).data().path("consentedAt").asText());
        edit.put("birthYear", THIS_YEAR - 13);
        assertThat(mine.put(INFO, edit).status()).isEqualTo(400);
        assertThat(mine.get(INFO).data().path("birthYear").asInt()).isEqualTo(THIS_YEAR - 14);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "nickname = NULL",
                "email = NULL",
                "withdrawn_at = now()",
                "withdrawn_at = now(), email = NULL",
                "terms_version = '2027-01-01'",
                "terms_agreed_at = now()"
            })
    @DisplayName("T-435-3 DB가 탈퇴한 회원과 아닌 회원의 모양, 동의 기록의 짝을 지킨다")
    void databaseKeepsShape(String change) {
        long memberId = fixtures.member(Role.BUYER);

        assertThatThrownBy(() ->
                        jdbc.sql("UPDATE members SET " + change + " WHERE id = " + memberId)
                                .update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("T-435-4 탈퇴하면 개인정보는 지우고 거래와 방송 기록은 남기며, 모든 기기의 로그인과 웹소켓이 풀린다")
    void withdraws() throws Exception {
        signup();
        Browser phone = Browser.login(port, email, PASSWORD);
        Browser laptop = Browser.login(port, email, PASSWORD);
        long id = memberId();
        Product product = fixtures.product(90_000, 5);
        long broadcast = fixtures.liveBroadcast(Instant.now().minusSeconds(60)).getId();
        assertThat(phone.order(UUID.randomUUID(), buy(product)).status()).isEqualTo(201);
        assertThat(phone.post("/api/cart", cart(product)).status()).isEqualTo(200);
        assertThat(
                        phone.post(INFO, Map.of("consent", OptionalInfoService.CONSENT_VERSION))
                                .status())
                .isEqualTo(200);
        assertThat(phone.put("/api/broadcasts/" + broadcast + "/like").status()).isEqualTo(200);
        chatRow(broadcast, id, "전에 쓴 글");
        notifications.send(NotificationKind.values()[0], broadcast, "알림", List.of(id));
        LiveSocket here = phone.connect();
        LiveSocket there = laptop.connect();
        Browser other = Browser.as(port, fixtures.member(Role.BUYER));

        assertThat(withdraw(phone, PASSWORD).status()).isEqualTo(200);

        here.closed.get(5, TimeUnit.SECONDS);
        there.closed.get(5, TimeUnit.SECONDS);
        assertThat(phone.get("/api/cart").status()).isEqualTo(401);
        assertThat(laptop.get("/api/cart").status()).isEqualTo(401);
        assertThat(sessions.findByPrincipalName(String.valueOf(id))).isEmpty();
        assertThat(other.get("/api/cart").status()).isEqualTo(200);
        assertThat(Browser.visit(port).tryLogin(email, PASSWORD).status()).isEqualTo(401);
        assertThat(count("cart_items WHERE buyer_id = " + id)).isZero();
        assertThat(count("notifications WHERE member_id = " + id)).isZero();
        assertThat(count("member_optional_info WHERE member_id = " + id)).isZero();
        assertThat(
                        count(
                                "members WHERE id = "
                                        + id
                                        + " AND email IS NULL AND nickname IS NULL AND password_hash = '!'"
                                        + " AND withdrawn_at IS NOT NULL AND terms_version IS NOT NULL"
                                        + " AND terms_agreed_at IS NOT NULL"))
                .isEqualTo(1);
        assertThat(count("orders WHERE buyer_id = " + id)).isEqualTo(1);
        assertThat(count("payments p JOIN orders o ON o.id = p.order_id WHERE buyer_id = " + id))
                .isEqualTo(1);
        assertThat(count("chat_messages WHERE member_id = " + id)).isEqualTo(1);
        assertThat(count("broadcast_likes WHERE member_id = " + id)).isEqualTo(1);
    }

    @Test
    @DisplayName("T-435-5 비밀번호를 다섯 번 틀리면 맞는 것도 받지 않고, 비밀번호 바꾸기와 함께 센다")
    void limitsAttempts() {
        signup();
        Browser mine = Browser.login(port, email, PASSWORD);
        for (int i = 0; i < 4; i++) {
            Answer wrong = withdraw(mine, "not-my-password");
            assertThat(wrong.status()).isEqualTo(400);
            assertThat(wrong.errorCode()).isEqualTo("VALIDATION_ERROR");
        }
        assertThat(
                        mine.put(
                                        "/api/auth/me/password",
                                        Map.of(
                                                "currentPassword",
                                                "not-my-password",
                                                "newPassword",
                                                "changed-password"))
                                .status())
                .isEqualTo(400);

        Answer blocked = withdraw(mine, PASSWORD);

        assertThat(blocked.status()).isEqualTo(429);
        assertThat(blocked.errorCode()).isEqualTo("TOO_MANY_ATTEMPTS");
        assertThat(mine.get("/api/cart").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("T-435-6 소비자가 아니거나, 로그인하지 않았거나, 비밀번호가 없으면 탈퇴하지 못한다")
    void onlyBuyers() {
        for (Role role : List.of(Role.COMPANY, Role.SHOWHOST, Role.ADMIN)) {
            long id = fixtures.member(role);
            assertThat(withdraw(Browser.as(port, id), "only-for-this-test").status())
                    .isEqualTo(403);
            assertThat(count("members WHERE id = " + id + " AND withdrawn_at IS NULL"))
                    .isEqualTo(1);
        }
        assertThat(withdraw(Browser.visit(port), PASSWORD).status()).isEqualTo(401);
        Browser buyer = Browser.as(port, fixtures.member(Role.BUYER));
        assertThat(buyer.post(PATH, Map.of()).status()).isEqualTo(400);
    }

    @Test
    @DisplayName("T-435-6 미리 만든 계정은 비밀번호를 보기 전에 거절한다")
    void rejectsPremade() {
        MemberRepository members = mock(MemberRepository.class);
        var premade =
                new TestAccountProperties.Account("buyer@example.com", "Buyer", Role.BUYER, "");
        var service =
                new WithdrawalService(
                        members,
                        store,
                        encoder,
                        new TestAccountProperties(List.of(premade)),
                        mock(AttemptLimiter.class),
                        sessions,
                        transaction);
        var me = new CurrentMember(1, "buyer@example.com", Role.BUYER);

        assertThatThrownBy(() -> service.withdraw(me, PASSWORD, "session", () -> {}))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_STATE));
        verifyNoInteractions(members);
    }

    @ParameterizedTest
    @ValueSource(strings = {"READY", "CONFIRMING", "REFUNDING", "REFUND_GIVEN_UP"})
    @DisplayName("T-435-7 결제 중이거나 환불이 끝나지 않았으면 아무것도 지우지 않고, 끝나면 탈퇴한다")
    void waitsForTrades(String state) {
        signup();
        Browser mine = Browser.login(port, email, PASSWORD);
        long id = memberId();
        Product product = fixtures.product(90_000, 5);
        if (state.startsWith("REFUND")) {
            long orderId =
                    mine.order(UUID.randomUUID(), buy(product)).data().path("orderId").asLong();
            assertThat(mine.cancelAll(orderId).status()).isEqualTo(200);
            jdbc.sql(
                            "UPDATE refunds SET refunded_at = NULL, failure = :failure,"
                                    + " next_ask_at = now() + interval '1 day' WHERE order_id = :id")
                    .param("failure", state.equals("REFUND_GIVEN_UP") ? "그만둠" : null)
                    .param("id", orderId)
                    .update();
        } else {
            assertThat(mine.place(UUID.randomUUID(), buy(product)).status()).isEqualTo(201);
            if (state.equals("CONFIRMING")) {
                jdbc.sql(
                                "UPDATE payments SET status = 'CONFIRMING', payment_key = :key,"
                                        + " asked_at = now() + interval '1 day' WHERE order_id IN"
                                        + " (SELECT id FROM orders WHERE buyer_id = :id)")
                        .param("key", UUID.randomUUID().toString())
                        .param("id", id)
                        .update();
            }
        }
        assertThat(mine.post("/api/cart", cart(product)).status()).isEqualTo(200);

        Answer refused = withdraw(mine, PASSWORD);

        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.errorCode()).isEqualTo("INVALID_STATE");
        assertThat(mine.get("/api/auth/me").status()).isEqualTo(200);
        assertThat(count("cart_items WHERE buyer_id = " + id)).isEqualTo(1);

        String orders = "(SELECT id FROM orders WHERE buyer_id = " + id + ")";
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
                                + id)
                .update();
        assertThat(withdraw(mine, PASSWORD).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("T-435-8 탈퇴하는 중에 온 주문, 채팅, 담기, 좋아요, 정보 저장, 이름 바꾸기는 기다렸다가 아무것도 남기지 않는다")
    void writersWaitForWithdrawal() throws Exception {
        signup();
        Browser mine = Browser.login(port, email, PASSWORD);
        long id = memberId();
        Product product = fixtures.product(90_000, 5);
        long broadcast = fixtures.liveBroadcast(Instant.now().minusSeconds(60)).getId();
        LiveSocket socket = mine.connect();
        var notices = socket.listen("/user/queue/notices");
        // 배송지를 미리 저장해 둔다. 잠근 뒤에 저장하면 주문이 아니라 배송지 저장이 기다린다.
        mine.delivery();

        try (ExecutorService threads = Executors.newCachedThreadPool();
                Connection withdrawing = dataSource.getConnection()) {
            withdrawing.setAutoCommit(false);
            run(
                    withdrawing,
                    "SELECT id FROM members WHERE id = " + id + " FOR NO KEY UPDATE",
                    "UPDATE members SET email = NULL, nickname = NULL, password_hash = '!',"
                            + " withdrawn_at = now() WHERE id = "
                            + id);
            List<Callable<Integer>> requests =
                    List.of(
                            () -> mine.place(UUID.randomUUID(), buy(product)).status(),
                            () -> mine.post("/api/cart", cart(product)).status(),
                            () ->
                                    mine.post(
                                                    INFO,
                                                    Map.of(
                                                            "consent",
                                                            OptionalInfoService.CONSENT_VERSION))
                                            .status(),
                            () ->
                                    mine.put(
                                                    "/api/auth/me/nickname",
                                                    Map.of("nickname", nickname + "2"))
                                            .status(),
                            () -> mine.put("/api/broadcasts/" + broadcast + "/like").status());
            List<Future<Integer>> answers = requests.stream().map(threads::submit).toList();
            socket.send(
                    "/pub/broadcasts/" + broadcast + "/chat",
                    Map.of("clientId", UUID.randomUUID(), "body", "탈퇴하는 중에 쓴 글"));
            threads.submit(() ->
                    notifications.send(NotificationKind.values()[0], broadcast, "알림", List.of(id)));
            waitingForLock(7);
            withdrawing.commit();

            for (int i = 0; i < 4; i++) {
                assertThat(answers.get(i).get(10, TimeUnit.SECONDS)).as("요청 %d", i).isEqualTo(401);
            }
            assertThat(answers.get(4).get(10, TimeUnit.SECONDS)).isEqualTo(200);
        }
        var rejected = LiveSocket.next(notices);
        assertThat(rejected.path("type").asText()).isEqualTo("CHAT_REJECTED");
        assertThat(rejected.at("/data/code").asText()).isEqualTo("UNAUTHORIZED");
        LiveSocket.pause(500);

        assertThat(count("orders WHERE buyer_id = " + id)).isZero();
        assertThat(count("cart_items WHERE buyer_id = " + id)).isZero();
        assertThat(count("member_optional_info WHERE member_id = " + id)).isZero();
        assertThat(count("broadcast_likes WHERE member_id = " + id)).isZero();
        assertThat(count("chat_messages WHERE member_id = " + id)).isZero();
        assertThat(count("notifications WHERE member_id = " + id)).isZero();
    }

    @Test
    @DisplayName("T-435-9 먼저 시작한 저장이 끝날 때까지 탈퇴가 기다렸다가 그것까지 지운다")
    void withdrawalWaitsForWriters() throws Exception {
        signup();
        Browser mine = Browser.login(port, email, PASSWORD);
        long id = memberId();
        Product product = fixtures.product(90_000, 5);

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
            Future<Answer> leaving = threads.submit(() -> withdraw(mine, PASSWORD));
            waitingForLock(1);
            writing.commit();

            assertThat(leaving.get(10, TimeUnit.SECONDS).status()).isEqualTo(200);
        }
        assertThat(count("cart_items WHERE buyer_id = " + id)).isZero();
    }

    @Test
    @DisplayName("T-435-10 탈퇴와 주문을 함께 보내면 결제 중인 주문을 가진 탈퇴 회원이 생기지 않는다")
    void racesWithOrder() throws Exception {
        Product product = fixtures.product(90_000, 50);
        for (int i = 0; i < 8; i++) {
            long id = fixtures.member(Role.BUYER);
            Browser one = Browser.as(port, id);
            Browser two = Browser.as(port, id);
            two.delivery();

            List<Integer> statuses =
                    together(
                            List.of(
                                    () -> withdraw(one, "only-for-this-test").status(),
                                    () -> two.place(UUID.randomUUID(), buy(product)).status()));

            assertThat(statuses.get(0)).isIn(200, 409);
            // 탈퇴가 이겼으면 주문은 401이고, 주문이 이겼으면 탈퇴가 막힌다.
            assertThat(statuses.get(1)).isEqualTo(statuses.get(0) == 200 ? 401 : 201);
            assertThat(
                            count(
                                    "orders o JOIN members m ON m.id = o.buyer_id WHERE m.id = "
                                            + id
                                            + " AND m.withdrawn_at IS NOT NULL"))
                    .isZero();
        }
    }

    @Test
    @DisplayName("T-435-11 탈퇴와 함께 들어온 로그인은 하나도 남지 않는다")
    void racesWithLogin() throws Exception {
        signup();
        Browser mine = Browser.login(port, email, PASSWORD);
        long id = memberId();
        List<Browser> others = IntStream.range(0, 4).mapToObj(i -> Browser.visit(port)).toList();
        List<Callable<Integer>> all = new ArrayList<>();
        all.add(() -> withdraw(mine, PASSWORD).status());
        others.forEach(other -> all.add(() -> other.tryLogin(email, PASSWORD).status()));

        List<Integer> statuses = together(all);

        assertThat(statuses.get(0)).isEqualTo(200);
        assertThat(statuses.subList(1, statuses.size())).isSubsetOf(200, 401);
        assertThat(sessions.findByPrincipalName(String.valueOf(id))).isEmpty();
        others.forEach(other -> assertThat(other.get("/api/cart").status()).isEqualTo(401));
    }

    @Test
    @DisplayName("T-435-11 탈퇴를 저장하기 직전에 들어온 로그인은, 그 뒤로 세션 저장소가 멈췄다 돌아와도 쓸 수 없다")
    void rejectsLoginMadeWhileWithdrawing() throws Exception {
        signup();
        Browser mine = Browser.login(port, email, PASSWORD);
        long id = memberId();
        Browser late = Browser.visit(port);
        List<Future<Answer>> logins = new CopyOnWriteArrayList<>();
        FindByIndexNameSessionRepository<?> stopping =
                mock(FindByIndexNameSessionRepository.class, delegatesTo(sessions));

        try (ExecutorService threads = Executors.newCachedThreadPool()) {
            doAnswer(
                            call -> {
                                if (!logins.isEmpty()) {
                                    throw new RedisConnectionFailureException("멈춤");
                                }
                                var found = sessions.findByPrincipalName(String.valueOf(id));
                                // 지울 세션을 이미 읽은 뒤라 이 로그인은 거기에 없다.
                                logins.add(threads.submit(() -> late.tryLogin(email, PASSWORD)));
                                untilDoneOrWaiting(logins.getFirst());
                                return found;
                            })
                    .when(stopping)
                    .findByPrincipalName(anyString());

            serviceWith(stopping)
                    .withdraw(new CurrentMember(id, email, Role.BUYER), PASSWORD, "none", () -> {});

            assertThat(late.get("/api/orders").status()).isEqualTo(401);
            assertThat(logins.getFirst().get(10, TimeUnit.SECONDS).status()).isEqualTo(401);
        }
        assertThat(late.get("/api/orders").status()).isEqualTo(401);
        assertThat(mine.get("/api/orders").status()).isEqualTo(401);
        assertThat(sessions.findByPrincipalName(String.valueOf(id))).isEmpty();
    }

    @Test
    @DisplayName("T-435-12 다른 로그인을 풀지 못하면 탈퇴도 되돌려 같은 비밀번호로 다시 할 수 있다")
    void rollsBackWhenSessionsRemain() {
        signup();
        Browser mine = Browser.login(port, email, PASSWORD);
        Browser.login(port, email, PASSWORD);
        long id = memberId();
        mine.post("/api/cart", cart(fixtures.product(90_000, 5)));
        FindByIndexNameSessionRepository<?> broken =
                mock(FindByIndexNameSessionRepository.class, delegatesTo(sessions));
        doThrow(new RedisConnectionFailureException("멈춤")).when(broken).deleteById(anyString());

        assertThatThrownBy(() ->
                        serviceWith(broken)
                                .withdraw(
                                        new CurrentMember(id, email, Role.BUYER),
                                        PASSWORD,
                                        "none",
                                        () -> {}))
                .isInstanceOf(RedisConnectionFailureException.class);

        assertThat(count("members WHERE id = " + id + " AND withdrawn_at IS NULL")).isEqualTo(1);
        assertThat(count("cart_items WHERE buyer_id = " + id)).isEqualTo(1);
        assertThat(withdraw(mine, PASSWORD).status()).isEqualTo(200);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("T-435-13 탈퇴를 한꺼번에 두 번 보내도 한 번만 되고 서버 오류가 나지 않는다")
    void withdrawsTwice(boolean sameBrowser) throws Exception {
        signup();
        Browser first = Browser.login(port, email, PASSWORD);
        Browser second = sameBrowser ? first : Browser.login(port, email, PASSWORD);
        long id = memberId();

        List<Integer> statuses =
                together(
                        List.of(
                                () -> withdraw(first, PASSWORD).status(),
                                () -> withdraw(second, PASSWORD).status()));

        assertThat(statuses).contains(200).isSubsetOf(200, 401, 403);
        assertThat(count("members WHERE id = " + id + " AND withdrawn_at IS NOT NULL"))
                .isEqualTo(1);
        assertThat(sessions.findByPrincipalName(String.valueOf(id))).isEmpty();
    }

    @Test
    @DisplayName("T-435-14 같은 이메일과 닉네임으로 다시 가입하면 전의 주문이 없는 새 회원이다")
    void signsUpAgain() {
        signup();
        Browser mine = Browser.login(port, email, PASSWORD);
        long before = memberId();
        mine.order(UUID.randomUUID(), buy(fixtures.product(90_000, 5)));
        assertThat(withdraw(mine, PASSWORD).status()).isEqualTo(200);

        signup();

        Browser again = Browser.login(port, email, PASSWORD);
        assertThat(memberId()).isNotEqualTo(before);
        assertThat(again.get("/api/auth/me").data().path("nickname").asText()).isEqualTo(nickname);
        assertThat(again.get("/api/orders").data().path("items")).isEmpty();
    }

    @Test
    @DisplayName("T-435-15 탈퇴한 회원의 전에 쓴 채팅은 '탈퇴한 회원'으로 보인다")
    void showsWithdrawnName() {
        signup();
        Browser mine = Browser.login(port, email, PASSWORD);
        long broadcast = fixtures.liveBroadcast(Instant.now().minusSeconds(60)).getId();
        chatRow(broadcast, memberId(), "전에 쓴 글");
        assertThat(withdraw(mine, PASSWORD).status()).isEqualTo(200);

        var chats = Browser.visit(port).get("/api/broadcasts/" + broadcast + "/chats").data();

        assertThat(chats.findValuesAsText("nickname")).containsExactly("탈퇴한 회원");
        assertThat(chats.findValuesAsText("body")).containsExactly("전에 쓴 글");
    }

    @ParameterizedTest
    @ValueSource(strings = {"탈퇴한 회원", " 탈퇴한회원 ", "탈 퇴 한 회 원", "탈퇴한_회원", "탈퇴한.회-원"})
    @DisplayName("T-435-16 '탈퇴한 회원'과 같아 보이는 닉네임은 가입할 때도 바꿀 때도 쓸 수 없다")
    void reservesWithdrawnName(String reserved) {
        Map<String, Object> body = signupBody();
        body.put("nickname", reserved);

        Answer joined = newcomer().post("/api/auth/signup", body);
        Answer renamed =
                Browser.as(port, fixtures.member(Role.BUYER))
                        .put("/api/auth/me/nickname", Map.of("nickname", reserved));

        assertThat(joined.errorCode()).isEqualTo("NICKNAME_TAKEN");
        assertThat(renamed.errorCode()).isEqualTo("NICKNAME_TAKEN");
    }

    @Test
    @DisplayName("T-435-17 탈퇴한 뒤 옛 화면에서 저장해도 401이고 아무것도 남지 않는다")
    void staleScreenCannotSave() {
        signup();
        Browser here = Browser.login(port, email, PASSWORD);
        Browser stale = Browser.login(port, email, PASSWORD);
        long id = memberId();
        assertThat(withdraw(here, PASSWORD).status()).isEqualTo(200);

        assertThat(
                        stale.post(INFO, Map.of("consent", OptionalInfoService.CONSENT_VERSION))
                                .status())
                .isEqualTo(401);
        assertThat(stale.put("/api/auth/me/nickname", Map.of("nickname", nickname + "2")).status())
                .isEqualTo(401);
        assertThat(stale.post("/api/cart", cart(fixtures.product(90_000, 5))).status())
                .isEqualTo(401);
        assertThat(count("member_optional_info WHERE member_id = " + id)).isZero();
        assertThat(count("cart_items WHERE buyer_id = " + id)).isZero();
    }

    @Test
    @DisplayName("T-435-31 주문 취소가 먼저면 탈퇴가 기다렸다가 끝나지 않은 환불 때문에 거절된다")
    void cancellationFirst() throws Exception {
        signup();
        Browser mine = Browser.login(port, email, PASSWORD);
        long id = memberId();
        long orderId = paidOrder(mine);
        // 환불이 끝나지 않은 채로 남게 토스의 취소를 한 번 실패시킨다.
        FakeToss.next(
                jdbc.sql("SELECT payment_key FROM payments WHERE order_id = :id")
                        .param("id", orderId)
                        .query(String.class)
                        .single(),
                Accident.CANCEL_BROKEN);

        try (ExecutorService threads = Executors.newCachedThreadPool();
                Connection holding = dataSource.getConnection()) {
            holding.setAutoCommit(false);
            run(holding, "SELECT id FROM orders WHERE id = " + orderId + " FOR UPDATE");
            Future<Answer> canceling = threads.submit(() -> mine.cancelAll(orderId));
            // 취소는 회원 줄을 잠근 채 주문 줄을 기다린다.
            waitingForLock(1);
            Future<Answer> leaving = threads.submit(() -> withdraw(mine, PASSWORD));
            waitingForLock(2);
            holding.commit();

            assertThat(canceling.get(10, TimeUnit.SECONDS).status()).isEqualTo(200);
            Answer refused = leaving.get(10, TimeUnit.SECONDS);
            assertThat(refused.status()).isEqualTo(409);
            assertThat(refused.errorCode()).isEqualTo("INVALID_STATE");
        }
        assertThat(count("members WHERE id = " + id + " AND withdrawn_at IS NULL")).isEqualTo(1);
    }

    @Test
    @DisplayName("T-435-31 탈퇴가 먼저면 주문 취소는 거절되고 환불이 생기지 않는다")
    void withdrawalBeforeCancellation() throws Exception {
        signup();
        Browser mine = Browser.login(port, email, PASSWORD);
        long id = memberId();
        long orderId = paidOrder(mine);
        assertThat(mine.post("/api/cart", cart(fixtures.product(90_000, 5))).status())
                .isEqualTo(200);
        Map<String, Object> items = new HashMap<>();
        items.put(
                "items",
                List.of(
                        Map.of(
                                "orderItemId",
                                jdbc.sql("SELECT id FROM order_items WHERE order_id = :id")
                                        .param("id", orderId)
                                        .query(Long.class)
                                        .single(),
                                "quantity",
                                1)));

        try (ExecutorService threads = Executors.newCachedThreadPool();
                Connection holding = dataSource.getConnection()) {
            holding.setAutoCommit(false);
            // 탈퇴가 회원 줄을 잠그고 환불을 살핀 다음, 장바구니를 지우는 데서 멈춘다.
            run(holding, "SELECT buyer_id FROM cart_items WHERE buyer_id = " + id + " FOR UPDATE");
            Future<Answer> leaving = threads.submit(() -> withdraw(mine, PASSWORD));
            waitingForLock(1);
            Future<Answer> canceling =
                    threads.submit(() ->
                            mine.post(
                                    UUID.randomUUID(),
                                    "/api/orders/" + orderId + "/cancel",
                                    items));
            waitingForLock(2);
            holding.commit();

            assertThat(leaving.get(10, TimeUnit.SECONDS).status()).isEqualTo(200);
            assertThat(canceling.get(10, TimeUnit.SECONDS).status()).isEqualTo(401);
        }
        assertThat(count("refunds WHERE order_id = " + orderId)).isZero();
        assertThat(count("order_cancellations WHERE order_id = " + orderId)).isZero();
    }

    private static String message(Answer answer) {
        return answer.body().at("/error/message").asText();
    }

    private long paidOrder(Browser buyer) {
        Answer ordered = buyer.order(UUID.randomUUID(), buy(fixtures.product(90_000, 5)));
        assertThat(ordered.status()).isEqualTo(201);
        return ordered.data().path("orderId").asLong();
    }

    private WithdrawalService serviceWith(FindByIndexNameSessionRepository<?> broken) {
        return new WithdrawalService(
                members,
                store,
                encoder,
                new TestAccountProperties(List.of()),
                mock(AttemptLimiter.class),
                broken,
                transaction);
    }

    private Browser newcomer() {
        // 한 IP에서 가입하는 횟수를 다른 시험과 나눠 쓰지 않게 곳마다 다른 IP로 한다.
        return Browser.visitFrom(port, "2001:db8::" + UUID.randomUUID().toString().substring(0, 4));
    }

    private Map<String, Object> signupBody() {
        Map<String, Object> body = new HashMap<>();
        body.put("email", email);
        body.put("password", PASSWORD);
        body.put("nickname", nickname);
        body.put("termsVersion", SignupService.TERMS_VERSION);
        body.put("over14", true);
        return body;
    }

    private void signup() {
        assertThat(newcomer().post("/api/auth/signup", signupBody()).status()).isEqualTo(201);
    }

    private long memberId() {
        return jdbc.sql("SELECT id FROM members WHERE email = :email")
                .param("email", email)
                .query(Long.class)
                .single();
    }

    private long count(String from) {
        return jdbc.sql("SELECT count(*) FROM " + from).query(Long.class).single();
    }

    private void chatRow(long broadcast, long member, String body) {
        jdbc.sql(
                        """
                        INSERT INTO chat_messages (broadcast_id, member_id, client_id, body, offset_ms, sent_at)
                        VALUES (:broadcast, :member, :client, :body, 1000, now())
                        """)
                .param("broadcast", broadcast)
                .param("member", member)
                .param("client", UUID.randomUUID())
                .param("body", body)
                .update();
    }

    /** 로그인이 끝났거나 탈퇴를 기다리며 멈출 때까지. */
    private void untilDoneOrWaiting(Future<Answer> login) {
        for (int i = 0; i < 200 && !login.isDone(); i++) {
            if (count("pg_stat_activity WHERE wait_event_type = 'Lock'") > 0) {
                return;
            }
            LiveSocket.pause(50);
        }
        assertThat(login.isDone()).isTrue();
    }

    private void waitingForLock(int waiters) {
        for (int i = 0; i < 200; i++) {
            if (count("pg_stat_activity WHERE wait_event_type = 'Lock'") >= waiters) {
                return;
            }
            LiveSocket.pause(50);
        }
        throw new AssertionError(
                "잠금을 기다리는 요청이 "
                        + waiters
                        + "개가 되지 않았다: "
                        + count("pg_stat_activity WHERE wait_event_type = 'Lock'"));
    }

    private static void run(Connection connection, String... statements) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            for (String sql : statements) {
                statement.execute(sql);
            }
        }
    }

    private static List<Integer> together(List<Callable<Integer>> work) throws Exception {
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
            List<Integer> answers = new ArrayList<>();
            for (var one : all) {
                answers.add(one.get());
            }
            return answers;
        }
    }

    private static Answer withdraw(Browser browser, String password) {
        return browser.post(PATH, Map.of("password", password));
    }

    private static Map<String, Object> info(int birthYear) {
        return Map.of("consent", OptionalInfoService.CONSENT_VERSION, "birthYear", birthYear);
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
