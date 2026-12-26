package com.tcomuse.global.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import com.tcomuse.support.LiveSocket;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.web.socket.WebSocketHttpHeaders;

/** 웹소켓을 실제로 이어, 약속한 주소만 열려 있는지 본다. */
@IntegrationTest
class RealtimeAccessTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private FindByIndexNameSessionRepository<?> sessions;

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-03 약속하지 않은 주소는 들을 수 없다")
    @ValueSource(
            strings = {
                "/sub/broadcasts/*",
                "/sub/**",
                "/sub/broadcasts/42/extra",
                "/sub/admin",
                "/queue/notices",
                "/queue/notices-user7",
                "/user/7/queue/notices",
                "/topic/anything"
            })
    void cannotListenElsewhere(String destination) throws Exception {
        LiveSocket socket = buyer().connect();
        socket.listen(destination);
        assertThat(socket.rejection.get(5, TimeUnit.SECONDS)).isEqualTo("FORBIDDEN");
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-03 화면이 서버인 척 소식을 보낼 수 없다")
    @ValueSource(
            strings = {
                "/sub/broadcasts/42",
                "/user/7/queue/notices",
                "/queue/notices",
                "/pub/broadcasts/42/end"
            })
    void cannotFakeNews(String destination) throws Exception {
        LiveSocket socket = buyer().connect();
        socket.send(destination, Map.of("type", "BROADCAST_ENDED"));
        assertThat(socket.rejection.get(5, TimeUnit.SECONDS)).isEqualTo("FORBIDDEN");
    }

    @Test
    @DisplayName("T-03 로그인하지 않으면 개인 소식을 들을 수 없다")
    void visitorHasNoNotices() throws Exception {
        LiveSocket listener = Browser.visit(port).connect();
        listener.listen("/user/queue/notices");
        assertThat(listener.rejection.get(5, TimeUnit.SECONDS)).isEqualTo("UNAUTHORIZED");
    }

    @Test
    @DisplayName("T-03 다른 사이트에서는 연결할 수 없다")
    void rejectsAnotherSite() {
        WebSocketHttpHeaders fromElsewhere = new WebSocketHttpHeaders();
        fromElsewhere.setOrigin("https://evil.example");
        LiveSocket socket = LiveSocket.tryOpen(buyer(), fromElsewhere, new StompHeaders());
        assertThatThrownBy(() -> socket.rejection.get(5, TimeUnit.SECONDS))
                .hasMessageContaining("403");
    }

    @Test
    @DisplayName("T-03 CSRF 토큰이 없거나 틀리면 연결할 수 없다")
    void rejectsWithoutCsrfToken() {
        Browser browser = buyer();
        for (StompHeaders csrf : List.of(new StompHeaders(), LiveSocket.csrf("wrong"))) {
            LiveSocket socket = LiveSocket.tryOpen(browser, new WebSocketHttpHeaders(), csrf);
            assertThat(socket.rejection)
                    .succeedsWithin(Duration.ofSeconds(5))
                    .isEqualTo("FORBIDDEN");
        }
    }

    @Test
    @DisplayName("T-11 로그아웃하면 그 로그인으로 이은 웹소켓만 끊긴다")
    void logoutClosesOnlyThatConnection() throws Exception {
        long host = fixtures.member(Role.SHOWHOST);
        Browser loggedOut = Browser.as(port, host);
        LiveSocket closed = loggedOut.connect();
        LiveSocket otherDevice = Browser.as(port, host).connect();

        assertThat(loggedOut.post("/api/auth/logout").status()).isEqualTo(200);

        closed.closed.get(5, TimeUnit.SECONDS);
        assertThat(otherDevice.isConnected()).isTrue();
    }

    @Test
    @DisplayName("T-12 서버에서 회원의 세션을 지우면 그 회원의 웹소켓만 끊긴다")
    void deletingSessionsClosesOnlyThatMembersConnections() throws Exception {
        long host = fixtures.member(Role.SHOWHOST);
        LiveSocket blocked = Browser.as(port, host).connect();
        LiveSocket someoneElse = buyer().connect();

        sessions.findByPrincipalName(String.valueOf(host)).keySet().forEach(sessions::deleteById);

        blocked.closed.get(5, TimeUnit.SECONDS);
        assertThat(someoneElse.isConnected()).isTrue();
    }

    // 배포에서는 로드밸런서가 HTTPS를 풀어 http로 넘긴다. 원래 주소를 못 알아보면 우리 화면의 연결까지 거부한다.
    @Test
    @DisplayName("T-03 로드밸런서 뒤에서도 우리 화면은 연결된다")
    void acceptsOurSiteBehindLoadBalancer() {
        WebSocketHttpHeaders forwarded = new WebSocketHttpHeaders();
        forwarded.setOrigin("https://localhost");
        forwarded.set("X-Forwarded-Proto", "https");
        forwarded.set("X-Forwarded-Port", "443");

        Browser browser = Browser.visit(port);
        LiveSocket socket = LiveSocket.tryOpen(browser, forwarded, LiveSocket.csrf(browser.csrf()));

        LiveSocket.pause(1_000);
        assertThat(socket.rejection).isNotDone();
        assertThat(socket.isConnected()).isTrue();
    }

    private Browser buyer() {
        return Browser.as(port, fixtures.member(Role.BUYER));
    }
}
