package com.tcomuse.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.tcomuse.auth.AttemptLimiter.Rule;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.IntegrationTest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.WebAuthenticationDetails;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 시험마다 다른 IP를 쓴다. 서버 하나를 함께 쓰므로 같은 IP면 앞 시험의 횟수가 섞인다. */
@IntegrationTest
class AttemptLimitTest {

    private static final String PASSWORD = "only-for-limits";
    private static final String WRONG = "wrong-password";

    @LocalServerPort private int port;
    @Autowired private AttemptLimiter limiter;
    @Autowired private JdbcClient jdbc;
    @Autowired private StringRedisTemplate redis;
    @Autowired private PasswordEncoder encoder;

    private final String ip = newIp();
    private final String email = newEmail();

    @Test
    @DisplayName("T-273-1 다섯 번 틀리면 맞는 비밀번호도 5분 동안 받지 않고, 이메일의 모양을 바꿔도 같다")
    void blocksAfterFiveFailures() {
        join(email);
        Browser browser = Browser.visitFrom(port, ip);

        for (int i = 0; i < 5; i++) {
            assertThat(browser.tryLogin(email, WRONG).status()).isEqualTo(401);
        }

        for (String same : List.of(email, email.toUpperCase(), " " + email + " ")) {
            assertBlocked(browser.tryLogin(same, PASSWORD), "5분 뒤");
        }
        // 앞쪽은 보낸 사람이 지어낼 수 있다. 로드밸런서가 맨 뒤에 붙인 것만 믿는다.
        assertBlocked(
                Browser.visitFrom(port, newIp() + ", " + ip).tryLogin(email, PASSWORD), "5분 뒤");
    }

    @Test
    @DisplayName("T-273-1 막힌 사람과 IP나 이메일이 다르면 로그인할 수 있다")
    void doesNotBlockOthers() {
        String neighbor = newEmail();
        join(email);
        join(neighbor);
        Browser attacker = Browser.visitFrom(port, ip);
        for (int i = 0; i < 6; i++) {
            attacker.tryLogin(email, WRONG);
        }
        assertBlocked(attacker.tryLogin(email, PASSWORD), "5분 뒤");

        assertThat(Browser.visitFrom(port, newIp()).tryLogin(email, PASSWORD).status())
                .isEqualTo(200);
        assertThat(Browser.visitFrom(port, ip).tryLogin(neighbor, PASSWORD).status())
                .isEqualTo(200);
    }

    @Test
    @DisplayName("T-273-1 로그인에 성공하면 틀린 횟수를 처음부터 센다")
    void successStartsOver() {
        join(email);

        for (int round = 0; round < 2; round++) {
            Browser browser = Browser.visitFrom(port, ip);
            for (int i = 0; i < 4; i++) {
                assertThat(browser.tryLogin(email, WRONG).status()).isEqualTo(401);
            }
            assertThat(browser.tryLogin(email, PASSWORD).status()).isEqualTo(200);
        }
    }

    @Test
    @DisplayName("T-273-1 비밀번호를 한꺼번에 넣어 봐도 다섯 번만 확인한다")
    void countsLoginsTogether() throws Exception {
        List<Browser> windows =
                IntStream.range(0, 20).mapToObj(i -> Browser.visitFrom(port, ip)).toList();

        // 없는 이메일도 똑같이 막아, 막히는지를 보고 가입한 이메일을 알아낼 수 없다.
        List<Integer> statuses =
                together(
                        windows.stream()
                                .<Callable<Integer>>map(
                                        window -> () -> window.tryLogin(email, WRONG).status())
                                .toList());

        assertThat(statuses).filteredOn(status -> status == 401).hasSize(5);
        assertThat(statuses).filteredOn(status -> status == 429).hasSize(15);
    }

    @Test
    @DisplayName("T-273-1 DB가 멈춰 실패한 로그인은 세지 않는다")
    void doesNotCountOutage() {
        MemberRepository members = mock(MemberRepository.class);
        when(members.findByEmail(email)).thenThrow(new DataAccessResourceFailureException("db"));
        var provider = new LimitedLoginProvider(new MemberLoginService(members), encoder, limiter);

        for (int i = 0; i < 6; i++) {
            assertThatThrownBy(() -> provider.authenticate(login()))
                    .isInstanceOf(AuthenticationServiceException.class);
        }

        // 다섯 번이 그대로 남아 있다.
        MemberRepository recovered = mock(MemberRepository.class);
        var again = new LimitedLoginProvider(new MemberLoginService(recovered), encoder, limiter);
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> again.authenticate(login()))
                    .isInstanceOf(BadCredentialsException.class);
        }
        assertThatThrownBy(() -> again.authenticate(login()))
                .isInstanceOf(LimitedLoginProvider.TooManyLogins.class);
    }

    @Test
    @DisplayName("T-273-2 한 IP에서 서른 번 가입하면 10분 동안 더 가입할 수 없고, 다른 IP에서는 된다")
    void limitsSignupsPerIp() {
        Browser hall = Browser.visitFrom(port, ip);
        for (int i = 0; i < 30; i++) {
            assertThat(signup(hall, newEmail(), newNickname()).status()).isEqualTo(201);
        }

        Answer blocked = signup(hall, email, newNickname());

        assertBlocked(blocked, "10분 뒤");
        assertThat(
                        jdbc.sql("SELECT count(*) FROM members WHERE email = :email")
                                .param("email", email)
                                .query(Integer.class)
                                .single())
                .isZero();
        assertThat(signup(Browser.visitFrom(port, newIp()), email, newNickname()).status())
                .isEqualTo(201);
        // 가입한 사람은 막힌 곳에서도 로그인한다.
        assertThat(hall.tryLogin(email, PASSWORD).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("T-273-2 실패한 가입은 세지 않는다")
    void doesNotCountFailedSignups() {
        Browser browser = Browser.visitFrom(port, ip);
        String taken = newNickname();
        assertThat(signup(browser, newEmail(), taken).status()).isEqualTo(201);

        for (int i = 0; i < 31; i++) {
            assertThat(signup(browser, email, taken).status()).isEqualTo(409);
        }

        assertThat(signup(browser, email, newNickname()).status()).isEqualTo(201);
    }

    @Test
    @DisplayName("T-273-2 한꺼번에 가입해도 정한 횟수만 되고, 그 횟수는 설정으로 바꾼다")
    void countsSignupsTogether() throws Exception {
        MemberRepository members = mock(MemberRepository.class);
        when(members.insertIfNew(any(), any(), any(), any(), any(), any())).thenReturn(1);
        var service =
                new SignupService(
                        members,
                        new BCryptPasswordEncoder(4),
                        new TestAccountProperties(List.of()),
                        limiter,
                        mock(OptionalInfoService.class),
                        new TransactionTemplate(mock(PlatformTransactionManager.class)),
                        3);
        var request =
                new SignupRequest(email, PASSWORD, "손님", null, SignupService.TERMS_VERSION, true);

        List<Boolean> joined =
                together(
                        Stream.<Callable<Boolean>>generate(() ->
                                        () -> {
                                            try {
                                                service.signup(request, ip);
                                                return true;
                                            } catch (BusinessException e) {
                                                return false;
                                            }
                                        })
                                .limit(12)
                                .toList());

        assertThat(joined).filteredOn(ok -> ok).hasSize(3);
    }

    @Test
    @DisplayName("T-273-1 T-273-2 시간이 지나면 풀리고, 막힌 동안 또 해도 늘지 않는다")
    void opensAgain() {
        for (boolean renewed : List.of(true, false)) {
            var rule = new Rule("test-" + renewed, 1, Duration.ofMinutes(10), renewed);
            assertThat(take(rule)).isEmpty();
            assertThat(take(rule).orElseThrow()).isBetween(Duration.ofMinutes(9), rule.window());

            pass(rule, ip, Duration.ofMinutes(4));

            assertThat(take(rule).orElseThrow())
                    .isBetween(Duration.ofMinutes(5), Duration.ofMinutes(6).plusSeconds(10));
            pass(rule, ip, Duration.ofMinutes(7));
            assertThat(take(rule)).isEmpty();
        }
    }

    @Test
    @DisplayName("T-273-1 T-273-2 로그인은 마지막에 틀린 때부터, 가입은 처음 가입한 때부터 시간을 잰다")
    void startsWindow() {
        for (boolean renewed : List.of(true, false)) {
            var rule = new Rule("window-" + renewed, 2, Duration.ofMinutes(10), renewed);
            take(rule);
            pass(rule, ip, Duration.ofMinutes(4));
            take(rule);

            Duration left = take(rule).orElseThrow();

            assertThat(left.compareTo(Duration.ofMinutes(8)) > 0).isEqualTo(renewed);
        }
    }

    @Test
    @DisplayName("T-273-1 네 번 틀리고 4분 뒤 DB가 멈춰 실패해도, 네 번은 처음처럼 1분 뒤에 잊힌다")
    void outageKeepsEarlierExpiry() {
        String who = ip + " " + email;
        for (int i = 0; i < 4; i++) {
            limiter.take(LimitedLoginProvider.RULE, who, UUID.randomUUID());
        }
        pass(LimitedLoginProvider.RULE, who, Duration.ofMinutes(4));
        MemberRepository members = mock(MemberRepository.class);
        when(members.findByEmail(email)).thenThrow(new DataAccessResourceFailureException("db"));
        var provider = new LimitedLoginProvider(new MemberLoginService(members), encoder, limiter);

        assertThatThrownBy(() -> provider.authenticate(login()))
                .isInstanceOf(AuthenticationServiceException.class);

        String key = AttemptLimiter.key(LimitedLoginProvider.RULE, who);
        assertThat(redis.opsForZSet().size(key)).isEqualTo(4);
        assertThat(redis.getExpire(key, TimeUnit.SECONDS)).isBetween(40L, 70L);
    }

    @Test
    @DisplayName("T-273-2 시간이 지나 새로 세기 시작한 뒤에 앞의 것을 되돌려도 새로 센 것은 줄지 않는다")
    void givesBackOnlyItsOwn() {
        var rule = new Rule("late", 2, Duration.ofMinutes(10), false);
        UUID old = UUID.randomUUID();
        limiter.take(rule, ip, old);
        pass(rule, ip, Duration.ofMinutes(11));

        // 비어 있을 때 되돌려도 다음부터 제대로 센다.
        limiter.giveBack(rule, ip, old);
        assertThat(take(rule)).isEmpty();
        limiter.giveBack(rule, ip, old);
        assertThat(take(rule)).isEmpty();
        assertThat(take(rule)).isPresent();
    }

    @Test
    @DisplayName("T-273-2 먼저 시작한 가입이 실패하면 처음 성공한 가입부터 시간을 잰다")
    void failedFirstSignupDoesNotStartWindow() {
        var rule = new Rule("first", 2, Duration.ofMinutes(10), false);
        UUID failed = UUID.randomUUID();
        limiter.take(rule, ip, failed);
        pass(rule, ip, Duration.ofMinutes(4));
        assertThat(take(rule)).isEmpty();
        limiter.giveBack(rule, ip, failed);
        assertThat(take(rule)).isEmpty();

        assertThat(take(rule).orElseThrow()).isGreaterThan(Duration.ofMinutes(8));
    }

    @Test
    @DisplayName("T-273-1 T-273-2 남은 시간이 0밀리초여도 1분 뒤로 알리고, 잘못된 제한 설정은 바로 막는다")
    void guardsMinutesAndRule() {
        assertThat(AttemptLimiter.inMinutes(Duration.ofMillis(-2))).isEqualTo("1분 뒤");
        assertThat(AttemptLimiter.inMinutes(Duration.ZERO)).isEqualTo("1분 뒤");
        assertThat(AttemptLimiter.inMinutes(Duration.ofMillis(1))).isEqualTo("1분 뒤");
        assertThat(AttemptLimiter.inMinutes(Duration.ofMillis(60_001))).isEqualTo("2분 뒤");

        assertThatThrownBy(() -> new Rule("bad", 0, Duration.ofMinutes(10), false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Rule("bad", -1, Duration.ofMinutes(10), false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Rule("bad", 1, Duration.ZERO, false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Rule("bad", 1, null, false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private Authentication login() {
        var request = new MockHttpServletRequest();
        request.setRemoteAddr(ip);
        var login = UsernamePasswordAuthenticationToken.unauthenticated(email, PASSWORD);
        login.setDetails(new WebAuthenticationDetails(request));
        return login;
    }

    /**
     * 이만큼 시간이 지난 것처럼 Redis에 적힌 때를 앞으로 옮긴다. 실제로 기다리면 오래 걸리고, PC의 Docker는 시계가 1초 넘게 뒤로 튀기도 해서 짧게 기다리는
     * 시험이 가끔 실패한다.
     */
    private void pass(Rule rule, String who, Duration time) {
        String key = AttemptLimiter.key(rule, who);
        long left = redis.getExpire(key, TimeUnit.MILLISECONDS) - time.toMillis();
        for (String attempt : redis.opsForZSet().range(key, 0, -1)) {
            redis.opsForZSet().incrementScore(key, attempt, -time.toMillis());
        }
        if (left > 0) {
            redis.expire(key, left, TimeUnit.MILLISECONDS);
        } else {
            redis.delete(key);
        }
    }

    private Optional<Duration> take(Rule rule) {
        return limiter.take(rule, ip, UUID.randomUUID());
    }

    private static <T> List<T> together(List<Callable<T>> all) throws Exception {
        try (ExecutorService threads = Executors.newFixedThreadPool(all.size())) {
            List<T> results = new ArrayList<>();
            for (Future<T> one : threads.invokeAll(all)) {
                results.add(one.get());
            }
            return results;
        }
    }

    private static void assertBlocked(Answer answer, String when) {
        assertThat(answer.status()).isEqualTo(429);
        assertThat(answer.errorCode()).isEqualTo("TOO_MANY_ATTEMPTS");
        assertThat(answer.body().at("/error/message").asText()).contains(when);
    }

    /** 가입 횟수가 섞이지 않게 다른 IP에서 가입해 둔다. */
    private void join(String email) {
        assertThat(signup(Browser.visitFrom(port, newIp()), email, newNickname()).status())
                .isEqualTo(201);
    }

    private static Answer signup(Browser browser, String email, String nickname) {
        return browser.post(
                "/api/auth/signup",
                Map.of(
                        "email",
                        email,
                        "password",
                        PASSWORD,
                        "nickname",
                        nickname,
                        "termsVersion",
                        SignupService.TERMS_VERSION,
                        "over14",
                        true));
    }

    private static String newEmail() {
        return "limit-" + UUID.randomUUID() + "@example.com";
    }

    private static String newNickname() {
        return "손님" + UUID.randomUUID().toString().substring(0, 13);
    }

    // 인터넷에서 쓰지 않는 시험용 주소(198.18.0.0/15). 10.x 같은 내부 주소는 로드밸런서로 보고 건너뛴다.
    private static String newIp() {
        int number = UUID.randomUUID().hashCode();
        return "198.%d.%d.%d".formatted(18 + (number >>> 16 & 1), number >>> 8 & 255, number & 255);
    }
}
