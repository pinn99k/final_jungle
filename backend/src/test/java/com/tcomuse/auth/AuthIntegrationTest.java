package com.tcomuse.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** 실제 PostgreSQL과 Redis로 로그인을 확인한다. Docker가 없는 PC에서는 건너뛰고 CI에서 실행한다. */
@SpringBootTest(
        webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = {
            "management.server.port=0",
            "TEST_ACCOUNT_PASSWORD=" + AuthIntegrationTest.PASSWORD,
            "TEST_ADMIN_PASSWORD=" + AuthIntegrationTest.ADMIN_PASSWORD
        })
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
// 이 클래스가 끝나면 DB도 꺼진다. 캐시에 남은 자막 파기 작업이 사라진 DB에 다시 접속하지 않게 함께 닫는다.
@DirtiesContext
class AuthIntegrationTest {

    static final String PASSWORD = "only-for-this-test";
    static final String ADMIN_PASSWORD = "only-for-admin-test";
    private static final String BUYER = "buyer@tcomuse.test";
    private static final String ADMIN = "admin@tcomuse.test";

    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    // 로컬·배포 Redis와 같은 알림 설정
    @Container
    @ServiceConnection(name = "redis")
    static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:7-alpine")
                    .withCommand("redis-server", "--notify-keyspace-events", "Egx")
                    .withExposedPorts(6379);

    @Autowired private MockMvc mockMvc;
    @Autowired private TestRestTemplate http;
    @Autowired private FindByIndexNameSessionRepository<?> sessions;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;
    @Autowired private TestAccountInitializer testAccounts;
    @MockitoSpyBean private MemberRepository members;
    @LocalManagementPort private int managementPort;
    @LocalServerPort private int port;

    @ParameterizedTest
    @CsvSource({
        "buyer@tcomuse.test, BUYER",
        "company@tcomuse.test, COMPANY",
        "company01@tcomuse.test, COMPANY",
        "company02@tcomuse.test, COMPANY",
        "company03@tcomuse.test, COMPANY",
        "company04@tcomuse.test, COMPANY",
        "company05@tcomuse.test, COMPANY",
        "company06@tcomuse.test, COMPANY",
        "company07@tcomuse.test, COMPANY",
        "company08@tcomuse.test, COMPANY",
        "company09@tcomuse.test, COMPANY",
        "company10@tcomuse.test, COMPANY",
        "showhost@tcomuse.test, SHOWHOST",
        "admin@tcomuse.test, ADMIN"
    })
    @DisplayName("T-08 미리 만든 계정으로 네 역할이 로그인한다")
    void 네_역할_모두_로그인하고_내_정보를_본다(String email, String role) throws Exception {
        Cookie session = session(login(email, passwordOf(email)).andExpect(status().isOk()));

        mockMvc.perform(get("/api/auth/me").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.email").value(email))
                .andExpect(jsonPath("$.data.role").value(role))
                .andExpect(jsonPath("$.data.password").doesNotExist());
    }

    @Test
    @DisplayName("T-09 비밀번호가 틀리거나 없는 계정이면 같은 답이 온다")
    void 비밀번호가_틀리거나_없는_계정이면_같은_401이다() throws Exception {
        String wrong = body(login(BUYER, "wrong").andExpect(status().isUnauthorized()));
        String unknown =
                body(login("none@tcomuse.test", PASSWORD).andExpect(status().isUnauthorized()));

        assertThat(wrong).contains("\"code\":\"UNAUTHORIZED\"").isEqualTo(unknown);
    }

    @Test
    void 이메일은_대소문자를_가리지_않는다() throws Exception {
        login("Buyer@TCOMUSE.test", PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value(BUYER));
    }

    @Test
    void 비밀번호는_해시로_저장한다() {
        String saved = passwordHash(BUYER);

        assertThat(saved).startsWith("$2").doesNotContain(PASSWORD);
        assertThat(encoder.matches(PASSWORD, saved)).isTrue();
    }

    @Test
    void 테스트_계정은_다시_켜도_늘지_않고_비밀번호만_설정값에_맞춘다() throws Exception {
        jdbc.update(
                "UPDATE members SET password_hash = ? WHERE email = ?",
                encoder.encode("old-password"),
                "company@tcomuse.test");

        testAccounts.run(null);

        login("company@tcomuse.test", PASSWORD).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM members", Integer.class))
                .isEqualTo(14);
    }

    @Test
    @Transactional
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("T-08 기존 회원과 겹치는 시연 계정만 건너뛰고 다음 기업을 만든다")
    void skipsConflictingAccounts(CapturedOutput output) {
        var roleConflict =
                new TestAccountProperties.Account(BUYER, "지민", Role.COMPANY, "different");
        var nameConflict =
                new TestAccountProperties.Account(
                        "company01@tcomuse.test", "다른상점", Role.COMPANY, "");
        var takenName =
                new TestAccountProperties.Account(
                        "taken@tcomuse.test", "살구상점01", Role.COMPANY, PASSWORD);
        var next =
                new TestAccountProperties.Account(
                        "next@tcomuse.test", "다음상점", Role.COMPANY, PASSWORD);
        String buyerHash = passwordHash(BUYER);
        String companyHash = passwordHash(nameConflict.email());

        new TestAccountInitializer(
                        new TestAccountProperties(
                                List.of(roleConflict, nameConflict, takenName, next)),
                        members,
                        encoder,
                        sessions)
                .run(null);

        members.flush();
        assertThat(passwordHash(BUYER)).isEqualTo(buyerHash);
        assertThat(passwordHash(nameConflict.email())).isEqualTo(companyHash);
        assertThat(members.findByEmail(takenName.email())).isEmpty();
        assertThat(members.findByEmail(next.email())).isPresent();
        assertThat(output.getOut())
                .contains("시연 계정 1번", "시연 계정 2번", "시연 계정 3번")
                .doesNotContain(BUYER, nameConflict.email(), takenName.email(), PASSWORD);
    }

    @Test
    void 다른_테스트_계정의_비밀번호로는_운영자로_로그인할_수_없다() throws Exception {
        login(ADMIN, PASSWORD).andExpect(status().isUnauthorized());
    }

    @Test
    void 비밀번호가_비어_있는_테스트_계정은_만들지_않는다() {
        String email = "blank@tcomuse.test";
        var blank = new TestAccountProperties.Account(email, "빈 비밀번호", Role.ADMIN, "");

        new TestAccountInitializer(
                        new TestAccountProperties(List.of(blank)), members, encoder, sessions)
                .run(null);

        assertThat(members.findByEmail(email)).isEmpty();
    }

    @Test
    void 비밀번호를_비우고_다시_켜면_기존_테스트_계정이_잠기고_세션도_끊긴다() throws Exception {
        Cookie session =
                session(login("company@tcomuse.test", PASSWORD).andExpect(status().isOk()));
        var blank =
                new TestAccountProperties.Account("company@tcomuse.test", "포근상점", Role.COMPANY, "");

        try {
            new TestAccountInitializer(
                            new TestAccountProperties(List.of(blank)), members, encoder, sessions)
                    .run(null);

            login("company@tcomuse.test", PASSWORD).andExpect(status().isUnauthorized());
            mockMvc.perform(get("/api/auth/me").cookie(session))
                    .andExpect(status().isUnauthorized());
            assertThat(passwordHash("company@tcomuse.test")).isEqualTo("!");
        } finally {
            testAccounts.run(null);
        }
    }

    @Test
    @DisplayName("T-12 테스트 계정의 비밀번호를 바꾸고 다시 켜면 그 계정의 예전 로그인만 풀린다")
    void 비밀번호를_바꾸고_다시_켜면_바뀐_계정의_세션만_끊긴다() throws Exception {
        Cookie changed =
                session(login("company@tcomuse.test", PASSWORD).andExpect(status().isOk()));
        Cookie unchanged = session(login(BUYER, PASSWORD).andExpect(status().isOk()));
        var company =
                new TestAccountProperties.Account(
                        "company@tcomuse.test", "포근상점", Role.COMPANY, "new-password");
        var buyer = new TestAccountProperties.Account(BUYER, "지민", Role.BUYER, PASSWORD);

        try {
            new TestAccountInitializer(
                            new TestAccountProperties(List.of(company, buyer)),
                            members,
                            encoder,
                            sessions)
                    .run(null);

            mockMvc.perform(get("/api/auth/me").cookie(changed))
                    .andExpect(status().isUnauthorized());
            mockMvc.perform(get("/api/auth/me").cookie(unchanged)).andExpect(status().isOk());
            login("company@tcomuse.test", "new-password").andExpect(status().isOk());
        } finally {
            testAccounts.run(null);
        }
    }

    @Test
    void 운영자와_다른_테스트_계정의_비밀번호가_같으면_켜지지_않는다() {
        var buyer = new TestAccountProperties.Account(BUYER, "지민", Role.BUYER, "same-password");
        var admin = new TestAccountProperties.Account(ADMIN, "운영자", Role.ADMIN, "same-password");
        var initializer =
                new TestAccountInitializer(
                        new TestAccountProperties(List.of(buyer, admin)),
                        members,
                        encoder,
                        sessions);

        assertThatThrownBy(() -> initializer.run(null)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("T-13 마지막 활동 뒤 12시간 동안 로그인이 유지된다")
    void 마지막_활동_뒤_12시간_동안_로그인이_유지된다() throws Exception {
        int memberId = JsonPath.read(body(login(BUYER, PASSWORD)), "$.data.id");

        assertThat(sessions.findByPrincipalName(String.valueOf(memberId)).values())
                .isNotEmpty()
                .allSatisfy(session ->
                        assertThat(session.getMaxInactiveInterval())
                                .isEqualTo(Duration.ofHours(12)));
    }

    @Test
    void DB_장애는_비밀번호_오류로_안내하지_않는다() throws Exception {
        String email = "broken@tcomuse.test";
        doThrow(new DataAccessResourceFailureException("db down")).when(members).findByEmail(email);

        login(email, PASSWORD)
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"));
    }

    // 운영자 API가 아직 없어 허용된 요청은 404가 나온다.
    @ParameterizedTest
    @CsvSource({
        "buyer@tcomuse.test, 403, FORBIDDEN",
        "company@tcomuse.test, 403, FORBIDDEN",
        "showhost@tcomuse.test, 403, FORBIDDEN",
        "admin@tcomuse.test, 404, NOT_FOUND"
    })
    @DisplayName("T-10 운영자 주소는 운영자만 쓸 수 있다")
    void 운영자_주소는_운영자만_쓸_수_있다(String email, int status, String code) throws Exception {
        Cookie session = session(login(email, passwordOf(email)));

        mockMvc.perform(get("/api/admin/anything").cookie(session))
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(code));
    }

    @Test
    @DisplayName("T-10 로그인하지 않으면 운영자 주소는 401이다")
    void 운영자_주소도_로그인하지_않으면_401이다() throws Exception {
        mockMvc.perform(get("/api/admin/anything"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    @Test
    void 로그인하지_않으면_401이고_세션을_만들지_않는다() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"))
                .andExpect(cookie().doesNotExist("SESSION"))
                .andExpect(cookie().exists("XSRF-TOKEN"));
    }

    @Test
    @DisplayName("T-10 허용 규칙이 없는 주소는 로그인해도 403이다")
    void 허용_규칙이_없는_주소는_로그인해도_403이다() throws Exception {
        Cookie session = session(login(BUYER, PASSWORD));

        mockMvc.perform(get("/api/not-opened").cookie(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("T-14 CSRF 토큰이 없으면 로그인과 로그아웃이 거부된다")
    void CSRF_토큰이_없으면_로그인과_로그아웃이_거부된다() throws Exception {
        Cookie session = session(login(BUYER, PASSWORD));

        mockMvc.perform(post("/api/auth/login").param("email", BUYER).param("password", PASSWORD))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/auth/logout").cookie(session)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/auth/me").cookie(session)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("T-11 로그아웃하면 로그인이 풀리고 다시 로그인할 수 있다")
    void 로그아웃하면_세션이_끝나고_다시_로그인할_수_있다() throws Exception {
        MockHttpServletResponse loggedIn = login(BUYER, PASSWORD).andReturn().getResponse();
        Cookie session = loggedIn.getCookie("SESSION");
        // 로그인하면 CSRF 토큰이 바뀐다. 이전 쿠키 삭제 뒤에 새 쿠키가 오고, 브라우저는 마지막 값을 쓴다.
        Cookie csrf =
                Arrays.stream(loggedIn.getCookies())
                        .filter(cookie -> cookie.getName().equals("XSRF-TOKEN"))
                        .reduce((before, last) -> last)
                        .orElseThrow();

        mockMvc.perform(
                        post("/api/auth/logout")
                                .cookie(session, csrf)
                                .header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(get("/api/auth/me").cookie(session)).andExpect(status().isUnauthorized());
        login(BUYER, PASSWORD).andExpect(status().isOk());
    }

    @Test
    @DisplayName("T-369-9 로그인하는 사이에 비밀번호가 바뀌면 로그인이 늦게 끝나도 받지 않고, 바꾼 기기는 남는다")
    void rejectsLoginOvertakenByPasswordChange() throws Exception {
        String email = newBuyer();
        Browser phone = Browser.login(port, email, PASSWORD);
        Optional<Member> before = members.findByEmail(email);
        CountDownLatch isRead = new CountDownLatch(1);
        CountDownLatch isChanged = new CountDownLatch(1);
        doAnswer(
                        call -> {
                            isRead.countDown();
                            assertThat(isChanged.await(10, TimeUnit.SECONDS)).isTrue();
                            return before;
                        })
                .when(members)
                .findByEmail(email);
        Browser late = Browser.visit(port);

        Answer login = loginWhileChanging(late, phone, email, isRead, isChanged);

        assertThat(login.status()).isEqualTo(401);
        assertThat(late.get("/api/auth/me").status()).isEqualTo(401);
        assertThat(phone.get("/api/auth/me").status()).isEqualTo(200);
        assertThat(sessions.findByPrincipalName(before.orElseThrow().getId().toString()))
                .hasSize(1);
    }

    @Test
    @DisplayName("T-369-9 비밀번호가 그대로인 것을 본 뒤에 바뀌면, 로그인이 끝나도 다음 요청부터 쓸 수 없다")
    void removesLoginFinishedAfterPasswordChange() throws Exception {
        String email = newBuyer();
        Browser phone = Browser.login(port, email, PASSWORD);
        long memberId = members.findByEmail(email).orElseThrow().getId();
        Optional<String> before = members.findPasswordHash(memberId);
        CountDownLatch isRead = new CountDownLatch(1);
        CountDownLatch isChanged = new CountDownLatch(1);
        doAnswer(
                        call -> {
                            isRead.countDown();
                            assertThat(isChanged.await(10, TimeUnit.SECONDS)).isTrue();
                            return before;
                        })
                .when(members)
                .findPasswordHash(memberId);
        Browser late = Browser.visit(port);

        loginWhileChanging(late, phone, email, isRead, isChanged);

        assertThat(late.get("/api/auth/me").status()).isEqualTo(401);
        assertThat(phone.get("/api/auth/me").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("T-369-9 비밀번호가 그대로인지 보지 못하면 로그인을 남기지 않는다")
    void leavesNoSessionWhenPasswordCannotBeChecked() {
        String email = newBuyer();
        long memberId = members.findByEmail(email).orElseThrow().getId();
        doThrow(new DataAccessResourceFailureException("db down"))
                .when(members)
                .findPasswordHash(memberId);
        Browser browser = Browser.visit(port);

        assertThat(browser.tryLogin(email, PASSWORD).status()).isEqualTo(500);

        assertThat(browser.get("/api/auth/me").status()).isEqualTo(401);
        assertThat(sessions.findByPrincipalName(String.valueOf(memberId))).isEmpty();
    }

    /** 로그인이 멈춘 사이에 다른 기기에서 비밀번호를 끝까지 바꾸고, 로그인을 마저 보낸다. */
    private static Answer loginWhileChanging(
            Browser late,
            Browser phone,
            String email,
            CountDownLatch isStopped,
            CountDownLatch isChanged)
            throws Exception {
        try (ExecutorService thread = Executors.newSingleThreadExecutor()) {
            Future<Answer> login = thread.submit(() -> late.tryLogin(email, PASSWORD));
            try {
                assertThat(isStopped.await(10, TimeUnit.SECONDS)).isTrue();
                Answer changed =
                        phone.put(
                                "/api/auth/me/password",
                                Map.of(
                                        "currentPassword",
                                        PASSWORD,
                                        "newPassword",
                                        "changed-password"));
                assertThat(changed.status()).isEqualTo(200);
            } finally {
                isChanged.countDown();
            }
            return login.get(10, TimeUnit.SECONDS);
        }
    }

    @AfterEach
    void removeNewBuyers() {
        // 회원 수를 세는 시험이 있다.
        jdbc.update("DELETE FROM members WHERE email LIKE 'late-%'");
    }

    private String newBuyer() {
        String email = "late-" + UUID.randomUUID() + "@example.com";
        String nickname = "늦은" + UUID.randomUUID().toString().substring(0, 8);
        members.insertIfNew(
                email, encoder.encode(PASSWORD), nickname, Role.BUYER.name(), null, Instant.now());
        return email;
    }

    @Test
    @DisplayName("T-12 회원의 세션을 지우면 바로 로그인이 풀린다")
    void 회원의_세션을_지우면_바로_로그인이_풀린다() throws Exception {
        String email = "showhost@tcomuse.test";
        ResultActions loggedIn = login(email, PASSWORD);
        Cookie session = session(loggedIn);
        int memberId = JsonPath.read(body(loggedIn), "$.data.id");

        sessions.findByPrincipalName(String.valueOf(memberId))
                .keySet()
                .forEach(sessions::deleteById);

        mockMvc.perform(get("/api/auth/me").cookie(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void 세션_쿠키는_HttpOnly_Secure_Lax다() throws Exception {
        String header =
                login(BUYER, PASSWORD).andReturn().getResponse().getHeaders("Set-Cookie").stream()
                        .filter(value -> value.startsWith("SESSION="))
                        .findFirst()
                        .orElseThrow();

        assertThat(header).contains("HttpOnly", "Secure", "SameSite=Lax");
    }

    @Test
    void 배포_상태_확인은_로그인_없이_된다() {
        var health =
                http.getForEntity(
                        "http://localhost:" + managementPort + "/actuator/health", String.class);

        assertThat(health.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(health.getBody()).satisfies(b -> assertThat(b).contains("UP"));
    }

    private static String passwordOf(String email) {
        return email.equals(ADMIN) ? ADMIN_PASSWORD : PASSWORD;
    }

    private String passwordHash(String email) {
        return jdbc.queryForObject(
                "SELECT password_hash FROM members WHERE email = ?", String.class, email);
    }

    private ResultActions login(String email, String password) throws Exception {
        Cookie csrf =
                mockMvc.perform(get("/api/health"))
                        .andReturn()
                        .getResponse()
                        .getCookie("XSRF-TOKEN");
        return mockMvc.perform(
                post("/api/auth/login")
                        .param("email", email)
                        .param("password", password)
                        .cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()));
    }

    private static Cookie session(ResultActions result) {
        return result.andReturn().getResponse().getCookie("SESSION");
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }
}
