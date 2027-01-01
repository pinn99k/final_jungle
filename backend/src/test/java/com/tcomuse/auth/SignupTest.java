package com.tcomuse.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.IntegrationTest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

@IntegrationTest
class SignupTest {

    private static final String PASSWORD = "only-for-signup";

    @LocalServerPort private int port;
    @Autowired private JdbcClient jdbc;

    private final String email = newEmail();
    private final String nickname = newNickname();

    @Test
    @DisplayName("T-264-1 가입하면 소비자가 되고, 그 이메일과 비밀번호로 로그인한다")
    void signsUpAndLogsIn() {
        Browser browser = Browser.visit(port);

        Answer answer = signup(browser, email.toUpperCase(), PASSWORD, " " + nickname + " ");

        assertThat(answer.status()).isEqualTo(201);
        // 가입만으로는 로그인되지 않는다.
        assertThat(browser.get("/api/auth/me").status()).isEqualTo(401);
        var me = Browser.login(port, email, PASSWORD).get("/api/auth/me").data();
        assertThat(me.path("email").asText()).isEqualTo(email);
        assertThat(me.path("nickname").asText()).isEqualTo(nickname);
        assertThat(me.path("role").asText()).isEqualTo("BUYER");
        assertThat(passwordHash()).startsWith("$2").doesNotContain(PASSWORD);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "COMPANY", "SHOWHOST"})
    @DisplayName("T-264-2 역할을 적어 보내도 소비자로만 가입된다")
    void ignoresRole(String role) {
        var body = new HashMap<>(body(email, PASSWORD, nickname));
        body.put("role", role);

        assertThat(Browser.visit(port).post("/api/auth/signup", body).status()).isEqualTo(201);

        assertThat(
                        jdbc.sql("SELECT role FROM members WHERE email = :email")
                                .param("email", email)
                                .query(String.class)
                                .single())
                .isEqualTo("BUYER");
    }

    @Test
    @DisplayName("T-264-3 대소문자만 다른 이메일로도 다시 가입할 수 없고, 먼저 만든 계정은 그대로다")
    void rejectsTakenEmail() {
        signup(Browser.visit(port), email, PASSWORD, nickname);

        Answer again =
                signup(Browser.visit(port), email.toUpperCase(), "another-password", newNickname());

        assertThat(again.status()).isEqualTo(409);
        assertThat(again.errorCode()).isEqualTo("EMAIL_TAKEN");
        var me = Browser.login(port, email, PASSWORD).get("/api/auth/me").data();
        assertThat(me.path("nickname").asText()).isEqualTo(nickname);
    }

    @Test
    @DisplayName("T-264-3 같은 이메일로 한꺼번에 가입해도 한 명만 된다")
    void rejectsTakenEmailTogether() throws Exception {
        assertOnlyOneSignsUp(i -> body(email, PASSWORD, nickname + i));
    }

    @Test
    @DisplayName("T-264-7 대소문자나 앞뒤 빈칸만 다른 닉네임으로도 가입할 수 없고, 그 이메일로는 다시 가입할 수 있다")
    void rejectsTakenNickname() {
        Browser browser = Browser.visit(port);
        signup(browser, newEmail(), PASSWORD, "Guest" + nickname);

        Answer taken = signup(browser, email, PASSWORD, " gUEST" + nickname + " ");

        assertThat(taken.status()).isEqualTo(409);
        assertThat(taken.errorCode()).isEqualTo("NICKNAME_TAKEN");
        assertThat(signup(browser, email, PASSWORD, nickname).status()).isEqualTo(201);
    }

    @Test
    @DisplayName("T-264-7 같은 닉네임으로 한꺼번에 가입해도 한 명만 된다")
    void rejectsTakenNicknameTogether() throws Exception {
        assertOnlyOneSignsUp(i -> body(newEmail(), PASSWORD, nickname));
    }

    @ParameterizedTest
    @CsvSource({
        "aDMIN@Example.com, 손님, EMAIL_TAKEN",
        "guest@example.com, ' admin ', NICKNAME_TAKEN"
    })
    @DisplayName("T-264-3 T-264-7 미리 만드는 계정의 이메일과 닉네임은 그 계정이 아직 없어도 쓸 수 없다")
    void rejectsReserved(String reservedEmail, String reservedNickname, ErrorCode code) {
        MemberRepository members = mock(MemberRepository.class);
        when(members.insertIfNew(any(), any(), any(), any(), any(), any())).thenReturn(1);
        var admin = new TestAccountProperties.Account("Admin@example.com", "Admin", Role.ADMIN, "");
        var service =
                new SignupService(
                        members,
                        new BCryptPasswordEncoder(4),
                        new TestAccountProperties(List.of(admin)),
                        mock(AttemptLimiter.class),
                        mock(OptionalInfoService.class),
                        new TransactionTemplate(mock(PlatformTransactionManager.class)),
                        30);

        service.signup(request(email, nickname), "203.0.113.1");

        var reserved = request(reservedEmail, reservedNickname);
        assertThatThrownBy(() -> service.signup(reserved, "203.0.113.1"))
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
        // 처음의 한 번만 저장한다.
        verify(members, times(1)).insertIfNew(any(), any(), any(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "운영자\u200B",
                "운영\u2060자",
                "운영자\u00A0",
                "운영자\u3164",
                "\u3164",
                "\u202E운영자",
                "운영\u0000자",
                // 자음과 모음을 나눠 적은 '운영자'
                "\u110B\u116E\u11AB\u110B\u1167\u11BC\u110C\u1161",
                "포근  상점",
                "ㅋㅋ",
                "손님😀",
            })
    @DisplayName("T-264-8 남과 똑같이 보일 수 있는 글자나 겹친 빈칸이 든 닉네임으로는 가입할 수 없다")
    void rejectsLookalikeNickname(String lookalike) {
        assertRejected(signup(Browser.visit(port), email, PASSWORD, lookalike));
    }

    @Test
    @DisplayName("T-264-8 완성된 한글, 영문, 숫자, 기호 _ . -와 한 칸짜리 빈칸은 쓸 수 있다")
    void acceptsPlainNickname() {
        String plain = "가힣 Az_0.9 " + nickname.substring(0, 11);

        assertThat(signup(Browser.visit(port), email, PASSWORD, plain).status()).isEqualTo(201);
    }

    private void assertOnlyOneSignsUp(IntFunction<Object> form) throws Exception {
        int people = 8;
        CyclicBarrier everyone = new CyclicBarrier(people);
        try (ExecutorService threads = Executors.newFixedThreadPool(people)) {
            var all =
                    IntStream.range(0, people)
                            .mapToObj(i -> {
                                Browser browser = Browser.visit(port);
                                return threads.submit(() -> {
                                    everyone.await(10, TimeUnit.SECONDS);
                                    return browser.post("/api/auth/signup", form.apply(i)).status();
                                });
                            })
                            .toList();
            int created = 0;
            for (var one : all) {
                int status = one.get();
                assertThat(status).isIn(201, 409);
                created += status == 201 ? 1 : 0;
            }
            assertThat(created).isEqualTo(1);
        }
    }

    @ParameterizedTest
    @CsvSource(
            nullValues = "null",
            value = {
                "null, only-for-signup, 지민",
                "'', only-for-signup, 지민",
                "이메일이 아님, only-for-signup, 지민",
                "name@localhost, only-for-signup, 지민",
                "a b@example.com, only-for-signup, 지민",
                "İ@example.com, only-for-signup, 지민",
                "ok@example.com, null, 지민",
                "ok@example.com, 7-chars, 지민",
                "ok@example.com, only-for-signup, null",
                "ok@example.com, only-for-signup, '   '",
                "ok@example.com, only-for-signup, 서른한글자가넘는이름은칸에들어가지않는다서른한글자가넘는이름은칸",
            })
    @DisplayName("T-264-4 비었거나 맞지 않는 값이면 가입되지 않고 까닭을 알려 준다")
    void rejectsBadValues(String badEmail, String password, String nickname) {
        assertRejected(signup(Browser.visit(port), badEmail, password, nickname));
    }

    @Test
    @DisplayName("T-264-4 비밀번호는 72바이트까지, 이메일은 254자까지다")
    void limits() {
        Browser browser = Browser.visit(port);
        assertRejected(signup(browser, email, "가".repeat(25), nickname));
        assertRejected(signup(browser, "a".repeat(243) + "@example.com", PASSWORD, nickname));

        assertThat(signup(browser, email, "가".repeat(24), nickname).status()).isEqualTo(201);
        Browser.login(port, email, "가".repeat(24));
    }

    @Test
    @DisplayName("T-264-5 CSRF 토큰이 없으면 가입할 수 없다")
    void needsCsrfToken() {
        HttpStatus status =
                RestClient.create("http://localhost:" + port)
                        .post()
                        .uri("/api/auth/signup")
                        .body(body(email, PASSWORD, nickname))
                        .exchange((request, response) ->
                                HttpStatus.valueOf(response.getStatusCode().value()));

        assertThat(status).isEqualTo(HttpStatus.FORBIDDEN);
    }

    private static SignupRequest request(String email, String nickname) {
        return new SignupRequest(
                email, PASSWORD, nickname, null, SignupService.TERMS_VERSION, true);
    }

    private static String newEmail() {
        return "new-" + UUID.randomUUID() + "@example.com";
    }

    private static String newNickname() {
        return "손님" + UUID.randomUUID().toString().substring(0, 13);
    }

    private static void assertRejected(Answer answer) {
        assertThat(answer.status()).isEqualTo(400);
        assertThat(answer.errorCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(answer.body().at("/error/message").asText())
                .isNotBlank()
                .isNotEqualTo("입력값이 올바르지 않습니다.");
    }

    private static Answer signup(Browser browser, String email, String password, String nickname) {
        return browser.post("/api/auth/signup", body(email, password, nickname));
    }

    private static Map<String, Object> body(String email, String password, String nickname) {
        // Map.of는 null을 담지 못한다.
        Map<String, Object> body = new HashMap<>();
        body.put("email", email);
        body.put("password", password);
        body.put("nickname", nickname);
        body.put("termsVersion", SignupService.TERMS_VERSION);
        body.put("over14", true);
        return body;
    }

    private String passwordHash() {
        return jdbc.sql("SELECT password_hash FROM members WHERE email = :email")
                .param("email", email)
                .query(String.class)
                .single();
    }
}
