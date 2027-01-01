package com.tcomuse.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import com.tcomuse.support.LiveSocket;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class AccountTest {

    private static final String NICKNAME = "/api/auth/me/nickname";
    private static final String PASSWORD = "/api/auth/me/password";
    private static final String OLD = "only-for-signup";
    private static final String NEW = "changed-password";

    @LocalServerPort private int port;
    @Autowired private JdbcClient jdbc;
    @Autowired private Fixtures fixtures;
    @Autowired private MemberRepository members;
    @Autowired private PasswordEncoder encoder;
    @Autowired private FindByIndexNameSessionRepository<?> sessions;
    @Autowired private TransactionTemplate transaction;

    private final String email = "new-" + UUID.randomUUID() + "@example.com";
    private final String nickname = newNickname();

    @Test
    @DisplayName("T-369-1 닉네임을 바꾸면 로그인해 둔 다른 기기와 전에 쓴 채팅에도 새 이름이 보인다")
    void changesNicknameEverywhere() {
        Browser phone = joined();
        Browser laptop = Browser.login(port, email, OLD);
        long broadcastId = fixtures.liveBroadcast(Instant.now().minusSeconds(60)).getId();
        jdbc.sql(
                        """
                        INSERT INTO chat_messages (broadcast_id, member_id, client_id, body, offset_ms, sent_at)
                        VALUES (:broadcast, :member, :client, '전에 쓴 글', 1000, now())
                        """)
                .param("broadcast", broadcastId)
                .param("member", memberId())
                .param("client", UUID.randomUUID())
                .update();
        String changed = newNickname();

        assertThat(changeNickname(phone, " " + changed + " ").status()).isEqualTo(200);

        assertThat(nicknameSeenBy(phone)).isEqualTo(changed);
        assertThat(nicknameSeenBy(laptop)).isEqualTo(changed);
        assertThat(nicknameSeenBy(Browser.login(port, email, OLD))).isEqualTo(changed);
        assertThat(
                        Browser.visit(port)
                                .get("/api/broadcasts/" + broadcastId + "/chats")
                                .data()
                                .findValuesAsText("nickname"))
                .containsExactly(changed);
    }

    @Test
    @DisplayName("T-369-2 대소문자만 다른 남의 닉네임으로는 바꿀 수 없고, 자기 것은 대소문자를 바꿀 수 있다")
    void rejectsTakenNickname() {
        Browser mine = joined();
        String others = "Guest" + newNickname();
        signup("other-" + email, others);

        Answer taken = changeNickname(mine, others.toUpperCase());

        assertThat(taken.status()).isEqualTo(409);
        assertThat(taken.errorCode()).isEqualTo("NICKNAME_TAKEN");
        assertThat(nicknameSeenBy(mine)).isEqualTo(nickname);
        String latin = "abc" + nickname;
        assertThat(changeNickname(mine, latin).status()).isEqualTo(200);
        assertThat(changeNickname(mine, "ABC" + nickname).status()).isEqualTo(200);
        assertThat(nicknameSeenBy(mine)).isEqualTo("ABC" + nickname);
    }

    @Test
    @DisplayName("T-369-2 여덟 명이 같은 닉네임으로 한꺼번에 바꿔도 한 명만 된다")
    void rejectsTakenNicknameTogether() throws Exception {
        String wanted = newNickname();
        List<Browser> people =
                IntStream.range(0, 8)
                        .mapToObj(i -> Browser.as(port, fixtures.member(Role.BUYER)))
                        .toList();

        assertThat(together(8, i -> changeNickname(people.get(i), wanted).status()))
                .containsOnly(200, 409)
                .filteredOn(status -> status == 200)
                .hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"운영자\u200B", "운영\u2060자", "포근  상점", "ㅋㅋ", "손님😀", "   ", ""})
    @DisplayName("T-369-2 가입할 때 쓸 수 없는 닉네임으로는 바꿀 수도 없다")
    void rejectsBadNickname(String bad) {
        Browser mine = joined();

        assertRejected(changeNickname(mine, bad));
        assertRejected(changeNickname(mine, null));
        assertRejected(changeNickname(mine, "가".repeat(31)));

        assertThat(nicknameSeenBy(mine)).isEqualTo(nickname);
    }

    @Test
    @DisplayName("T-369-2 미리 만드는 계정의 닉네임은 그 계정이 아직 없어도 쓸 수 없다")
    void rejectsReservedNickname() {
        // 진짜 DB로 하면 다른 시험이 만든 계정 때문에 DB가 막아도 통과한다. DB에 묻기 전에 막는지 본다.
        MemberRepository members = mock(MemberRepository.class);
        var admin = new TestAccountProperties.Account("admin@example.com", "Admin", Role.ADMIN, "");
        var service = serviceWith(members, mock(FindByIndexNameSessionRepository.class), admin);
        var me = new CurrentMember(1, "buyer@example.com", Role.BUYER);

        assertThatThrownBy(() -> service.changeNickname(me, " admin "))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.NICKNAME_TAKEN));
        verifyNoInteractions(members);
    }

    @Test
    @DisplayName("T-369-3 비밀번호를 바꾸면 새 것으로만 로그인되고, 바꾼 기기만 남고 나머지 로그인과 웹소켓은 풀린다")
    void changesPassword() throws Exception {
        Browser phone = joined();
        Browser laptop = Browser.login(port, email, OLD);
        LiveSocket watching = laptop.connect();
        LiveSocket mine = phone.connect();
        Browser other = Browser.as(port, fixtures.member(Role.BUYER));

        assertThat(changePassword(phone, OLD, NEW).status()).isEqualTo(200);

        assertThat(laptop.get("/api/auth/me").status()).isEqualTo(401);
        watching.closed.get(5, TimeUnit.SECONDS);
        assertThat(phone.get("/api/auth/me").status()).isEqualTo(200);
        assertThat(mine.isConnected()).isTrue();
        assertThat(other.get("/api/auth/me").status()).isEqualTo(200);
        assertThat(Browser.visit(port).tryLogin(email, OLD).status()).isEqualTo(401);
        assertThat(Browser.visit(port).tryLogin(email, NEW).status()).isEqualTo(200);
        assertThat(passwordHash()).startsWith("$2").doesNotContain(NEW);
    }

    /** 다른 로그인을 몇 개 지운 뒤에 실패하는지. 음수면 찾는 것부터 실패한다. */
    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 1})
    @DisplayName("T-369-9 다른 기기의 로그인을 찾거나 지우다 실패하면 비밀번호도 바뀌지 않고, 같은 비밀번호로 다시 바꿀 수 있다")
    void keepsPasswordWhenSessionsRemain(int deletedBeforeFailure) {
        Browser phone = joined();
        String who = String.valueOf(memberId());
        String phoneSession = sessions.findByPrincipalName(who).keySet().iterator().next();
        List<Browser> others =
                List.of(Browser.login(port, email, OLD), Browser.login(port, email, OLD));
        FindByIndexNameSessionRepository<?> broken =
                mock(FindByIndexNameSessionRepository.class, delegatesTo(sessions));
        var stopped = new RedisConnectionFailureException("멈춤");
        AtomicInteger deleted = new AtomicInteger();
        if (deletedBeforeFailure < 0) {
            doThrow(stopped).when(broken).findByPrincipalName(who);
        }
        doAnswer(
                        call -> {
                            if (deleted.getAndIncrement() >= deletedBeforeFailure) {
                                throw stopped;
                            }
                            sessions.deleteById(call.getArgument(0));
                            return null;
                        })
                .when(broken)
                .deleteById(anyString());
        AttemptLimiter limiter = mock(AttemptLimiter.class);
        var service =
                new AccountService(
                        members,
                        encoder,
                        new TestAccountProperties(List.of()),
                        limiter,
                        broken,
                        transaction);
        var me = new CurrentMember(memberId(), email, Role.BUYER);

        assertThatThrownBy(() -> service.changePassword(me, OLD, NEW, phoneSession))
                .isSameAs(stopped);

        // 틀린 것으로 세면 되풀이하다가 맞는 비밀번호까지 막힌다.
        verify(limiter).giveBack(eq(AccountService.RULE), eq(who), any());
        assertThat(Browser.visit(port).tryLogin(email, NEW).status()).isEqualTo(401);
        assertThat(Browser.visit(port).tryLogin(email, OLD).status()).isEqualTo(200);
        assertThat(changePassword(phone, OLD, NEW).status()).isEqualTo(200);
        assertThat(others).allMatch(browser -> browser.get("/api/auth/me").status() == 401);
        assertThat(phone.get("/api/auth/me").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("T-369-9 다른 로그인을 푸는 사이에 전의 비밀번호로 들어온 로그인도 남지 않는다")
    void removesLoginMadeWhileChanging() {
        Browser phone = joined();
        String who = String.valueOf(memberId());
        String phoneSession = sessions.findByPrincipalName(who).keySet().iterator().next();
        Browser.login(port, email, OLD);
        FindByIndexNameSessionRepository<?> slow =
                mock(FindByIndexNameSessionRepository.class, delegatesTo(sessions));
        List<Browser> late = new CopyOnWriteArrayList<>();
        doAnswer(
                        call -> {
                            if (late.isEmpty()) {
                                late.add(Browser.login(port, email, OLD));
                            }
                            sessions.deleteById(call.getArgument(0));
                            return null;
                        })
                .when(slow)
                .deleteById(anyString());
        var service =
                new AccountService(
                        members,
                        encoder,
                        new TestAccountProperties(List.of()),
                        mock(AttemptLimiter.class),
                        slow,
                        transaction);

        service.changePassword(
                new CurrentMember(memberId(), email, Role.BUYER), OLD, NEW, phoneSession);

        assertThat(late).hasSize(1);
        assertThat(late.getFirst().get("/api/auth/me").status()).isEqualTo(401);
        assertThat(phone.get("/api/auth/me").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("T-369-4 지금 비밀번호가 틀리거나 새 비밀번호가 너무 짧거나 길면 아무것도 바뀌지 않는다")
    void rejectsBadPassword() {
        Browser phone = joined();
        Browser laptop = Browser.login(port, email, OLD);

        assertRejected(changePassword(phone, "wrong-password", NEW));
        assertRejected(changePassword(phone, null, NEW));
        assertRejected(changePassword(phone, OLD, null));
        assertRejected(changePassword(phone, OLD, "7-chars"));
        assertRejected(changePassword(phone, OLD, "가".repeat(25)));

        assertThat(laptop.get("/api/auth/me").status()).isEqualTo(200);
        assertThat(Browser.visit(port).tryLogin(email, OLD).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("T-369-4 지금 비밀번호를 다섯 번 틀리면 맞는 것도 받지 않고, 다른 회원은 바꿀 수 있다")
    void limitsWrongPasswords() {
        Browser phone = joined();
        for (int i = 0; i < 5; i++) {
            assertThat(changePassword(phone, "wrong-" + i, NEW).status()).isEqualTo(400);
        }

        Answer blocked = changePassword(phone, OLD, NEW);

        assertThat(blocked.status()).isEqualTo(429);
        assertThat(blocked.errorCode()).isEqualTo("TOO_MANY_ATTEMPTS");
        assertThat(blocked.body().at("/error/message").asText()).contains("5분 뒤");
        // 로그인까지 막지는 않는다.
        assertThat(Browser.visit(port).tryLogin(email, OLD).status()).isEqualTo(200);
        String othersEmail = "other-" + email;
        signup(othersEmail, newNickname());
        assertThat(changePassword(Browser.login(port, othersEmail, OLD), OLD, NEW).status())
                .isEqualTo(200);
    }

    @Test
    @DisplayName("T-369-4 네 번 틀리고 바꾸면 처음부터 다시 센다")
    void forgetsWrongPasswordsAfterChange() {
        Browser phone = joined();
        for (int i = 0; i < 4; i++) {
            changePassword(phone, "wrong-" + i, NEW);
        }
        assertThat(changePassword(phone, OLD, NEW).status()).isEqualTo(200);

        assertThat(changePassword(phone, OLD, "another-password").status()).isEqualTo(400);
        assertThat(changePassword(phone, NEW, "another-password").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("T-369-4 같은 비밀번호를 확인하고 두 기기에서 한꺼번에 바꾸면 한 번만 된다")
    void changesPasswordOnce() throws Exception {
        List<Browser> devices = List.of(joined(), Browser.login(port, email, OLD));

        List<Integer> statuses =
                together(2, i -> changePassword(devices.get(i), OLD, "password-of-" + i).status());

        assertThat(statuses).filteredOn(status -> status == 200).hasSize(1);
        int winner = statuses.indexOf(200);
        assertThat(Browser.visit(port).tryLogin(email, "password-of-" + winner).status())
                .isEqualTo(200);
        assertThat(Browser.visit(port).tryLogin(email, "password-of-" + (1 - winner)).status())
                .isEqualTo(401);
    }

    @Test
    @DisplayName("T-369-5 로그인하지 않았으면 닉네임과 비밀번호를 바꿀 수 없다")
    void needsLogin() {
        Browser visitor = Browser.visit(port);

        assertThat(changeNickname(visitor, nickname).status()).isEqualTo(401);
        assertThat(changePassword(visitor, OLD, NEW).status()).isEqualTo(401);
    }

    @ParameterizedTest
    @EnumSource(
            value = Role.class,
            names = {"BUYER"},
            mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("T-369-5 소비자가 아니면 바꿀 수 없다")
    void isForBuyers(Role role) {
        long memberId = fixtures.member(role);
        Browser browser = Browser.as(port, memberId);

        assertThat(changeNickname(browser, nickname).status()).isEqualTo(403);
        assertThat(changePassword(browser, OLD, NEW).status()).isEqualTo(403);
        assertThat(nicknameSeenBy(browser)).isEqualTo(Fixtures.nicknameOf(memberId));
    }

    @Test
    @DisplayName("T-369-5 미리 만든 계정은 소비자여도 바꿀 수 없다")
    void keepsPremadeAccounts() {
        MemberRepository members = mock(MemberRepository.class);
        FindByIndexNameSessionRepository<?> sessions = mock(FindByIndexNameSessionRepository.class);
        var shared = new TestAccountProperties.Account("Buyer@example.com", "지민", Role.BUYER, "");
        var service = serviceWith(members, sessions, shared);
        var me = new CurrentMember(1, "buyer@example.com", Role.BUYER);

        assertThatThrownBy(() -> service.changeNickname(me, nickname))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_STATE));
        assertThatThrownBy(() -> service.changePassword(me, OLD, NEW, "session"))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_STATE));
        verifyNoInteractions(members, sessions);
    }

    @Test
    @DisplayName("T-369-7 두 탭에서 닉네임과 비밀번호를 번갈아 바꿔도 앞에서 바꾼 것이 되돌아가지 않는다")
    void keepsEarlierChangesOfOtherTab() {
        Browser tabs = joined();
        String first = newNickname();
        String second = newNickname();

        assertThat(changeNickname(tabs, first).status()).isEqualTo(200);
        assertThat(changePassword(tabs, OLD, NEW).status()).isEqualTo(200);
        assertThat(nicknameSeenBy(tabs)).isEqualTo(first);
        assertThat(changeNickname(tabs, second).status()).isEqualTo(200);
        // 옛 화면에 적어 둔, 바꾸기 전의 비밀번호다.
        assertRejected(changePassword(tabs, OLD, "from-old-tab"));

        assertThat(nicknameSeenBy(tabs)).isEqualTo(second);
        assertThat(Browser.visit(port).tryLogin(email, NEW).status()).isEqualTo(200);
        assertThat(Browser.visit(port).tryLogin(email, "from-old-tab").status()).isEqualTo(401);
    }

    @Test
    @DisplayName("T-369-7 한 브라우저의 두 탭에서 비밀번호를 한꺼번에 바꾸면 한 번만 되고 로그인은 남는다")
    void changesPasswordOnceInTwoTabs() throws Exception {
        Browser tabs = joined();

        List<Integer> statuses =
                together(2, i -> changePassword(tabs, OLD, "password-of-" + i).status());

        assertThat(statuses).containsExactlyInAnyOrder(200, 400);
        assertThat(tabs.get("/api/auth/me").status()).isEqualTo(200);
        assertThat(
                        Browser.visit(port)
                                .tryLogin(email, "password-of-" + statuses.indexOf(200))
                                .status())
                .isEqualTo(200);
    }

    @Test
    @DisplayName("T-369-8 다른 탭에서 계정이 바뀌기 전에 받은 토큰으로 보내면 새로 로그인한 사람의 것이 바뀌지 않는다")
    void rejectsRequestOfPreviousAccount() {
        String othersEmail = "other-" + email;
        String othersNickname = newNickname();
        signup(othersEmail, othersNickname);
        Browser tabs = joined();
        String oldToken = tabs.csrf();
        assertThat(tabs.tryLogin(othersEmail, OLD).status()).isEqualTo(200);

        assertThat(
                        tabs.putWithOldCsrf(NICKNAME, Map.of("nickname", newNickname()), oldToken)
                                .status())
                .isEqualTo(403);
        assertThat(
                        tabs.putWithOldCsrf(
                                        PASSWORD,
                                        Map.of("currentPassword", OLD, "newPassword", NEW),
                                        oldToken)
                                .status())
                .isEqualTo(403);

        assertThat(nicknameSeenBy(tabs)).isEqualTo(othersNickname);
        assertThat(Browser.visit(port).tryLogin(othersEmail, OLD).status()).isEqualTo(200);
    }

    /** 이 계정을 미리 만드는 서버. */
    private static AccountService serviceWith(
            MemberRepository members,
            FindByIndexNameSessionRepository<?> sessions,
            TestAccountProperties.Account premade) {
        return new AccountService(
                members,
                new BCryptPasswordEncoder(4),
                new TestAccountProperties(List.of(premade)),
                mock(AttemptLimiter.class),
                sessions,
                mock(TransactionTemplate.class));
    }

    /** 가입하고 로그인한 사람. */
    private Browser joined() {
        signup(email, nickname);
        return Browser.login(port, email, OLD);
    }

    private void signup(String email, String nickname) {
        // 한 IP에서 가입하는 횟수를 다른 시험과 나눠 쓰지 않게 곳마다 다른 IP로 한다.
        Browser browser =
                Browser.visitFrom(
                        port, "2001:db8::" + UUID.randomUUID().toString().substring(0, 4));
        assertThat(
                        browser.post(
                                        "/api/auth/signup",
                                        Map.of(
                                                "email",
                                                email,
                                                "password",
                                                OLD,
                                                "nickname",
                                                nickname,
                                                "termsVersion",
                                                SignupService.TERMS_VERSION,
                                                "over14",
                                                true))
                                .status())
                .isEqualTo(201);
    }

    private static Answer changeNickname(Browser browser, String nickname) {
        // Map.of는 null을 담지 못한다.
        Map<String, Object> body = new HashMap<>();
        body.put("nickname", nickname);
        return browser.put(NICKNAME, body);
    }

    private static Answer changePassword(Browser browser, String current, String changed) {
        Map<String, Object> body = new HashMap<>();
        body.put("currentPassword", current);
        body.put("newPassword", changed);
        return browser.put(PASSWORD, body);
    }

    private static List<Integer> together(int people, IntFunction<Integer> work) throws Exception {
        CyclicBarrier everyone = new CyclicBarrier(people);
        try (ExecutorService threads = Executors.newFixedThreadPool(people)) {
            var all =
                    IntStream.range(0, people)
                            .mapToObj(i ->
                                    threads.submit(() -> {
                                        everyone.await(10, TimeUnit.SECONDS);
                                        return work.apply(i);
                                    }))
                            .toList();
            List<Integer> answers = new ArrayList<>();
            for (var one : all) {
                answers.add(one.get());
            }
            return answers;
        }
    }

    private static void assertRejected(Answer answer) {
        assertThat(answer.status()).isEqualTo(400);
        assertThat(answer.errorCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(answer.body().at("/error/message").asText())
                .isNotBlank()
                .isNotEqualTo("입력값이 올바르지 않습니다.");
    }

    private static String nicknameSeenBy(Browser browser) {
        return browser.get("/api/auth/me").data().path("nickname").asText();
    }

    private static String newNickname() {
        return "손님" + UUID.randomUUID().toString().substring(0, 13);
    }

    private long memberId() {
        return jdbc.sql("SELECT id FROM members WHERE email = :email")
                .param("email", email)
                .query(Long.class)
                .single();
    }

    private String passwordHash() {
        return jdbc.sql("SELECT password_hash FROM members WHERE email = :email")
                .param("email", email)
                .query(String.class)
                .single();
    }
}
