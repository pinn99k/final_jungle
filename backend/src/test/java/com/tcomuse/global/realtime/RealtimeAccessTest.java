package com.tcomuse.global.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tcomuse.support.Browser;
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
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.web.socket.WebSocketHttpHeaders;

/** 실제 로그인 쿠키로 웹소켓을 이어, 약속한 주소만 열려 있는지 본다. */
@IntegrationTest
class RealtimeAccessTest {

    @LocalServerPort private int port;

    @Test
    @DisplayName("T-10 로그아웃하면 그 로그인으로 이은 연결만 끊긴다")
    void logoutClosesOnlyThatSession() throws Exception {
        Browser loggedOut = Browser.login(port, Browser.HOST);
        LiveSocket closed = loggedOut.connect();
        LiveSocket otherDevice = Browser.login(port, Browser.HOST).connect();

        assertThat(loggedOut.post("/api/auth/logout").status()).isEqualTo(200);

        closed.closed.get(5, TimeUnit.SECONDS);
        assertThat(otherDevice.isConnected()).isTrue();
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-10 약속하지 않은 주소는 들을 수 없다")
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
        LiveSocket socket = Browser.login(port, Browser.BUYER).connect();
        socket.listen(destination);
        assertThat(socket.rejection.get(5, TimeUnit.SECONDS)).isEqualTo("FORBIDDEN");
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-10 화면이 서버인 척 소식을 보낼 수 없다")
    @ValueSource(
            strings = {
                "/sub/broadcasts/42",
                "/user/7/queue/notices",
                "/queue/notices",
                "/pub/broadcasts/42/end"
            })
    void cannotFakeNews(String destination) throws Exception {
        LiveSocket socket = Browser.login(port, Browser.BUYER).connect();
        socket.send(destination, Map.of("type", "BROADCAST_ENDED"));
        assertThat(socket.rejection.get(5, TimeUnit.SECONDS)).isEqualTo("FORBIDDEN");
    }

    @Test
    @DisplayName("T-10 로그인하지 않으면 채팅을 쓰거나 개인 소식을 들을 수 없다")
    void visitorCanOnlyWatch() throws Exception {
        LiveSocket writer = Browser.visit(port).connect();
        writer.send("/pub/broadcasts/42/chat", Map.of("body", "x"));
        assertThat(writer.rejection.get(5, TimeUnit.SECONDS)).isEqualTo("UNAUTHORIZED");

        LiveSocket listener = Browser.visit(port).connect();
        listener.listen("/user/queue/notices");
        assertThat(listener.rejection.get(5, TimeUnit.SECONDS)).isEqualTo("UNAUTHORIZED");
    }

    @Test
    @DisplayName("T-10 다른 사이트에서는 연결할 수 없다")
    void rejectsAnotherSite() {
        Browser browser = Browser.login(port, Browser.BUYER);
        WebSocketHttpHeaders fromElsewhere = new WebSocketHttpHeaders();
        fromElsewhere.setOrigin("https://evil.example");
        LiveSocket socket = LiveSocket.tryOpen(browser, fromElsewhere, new StompHeaders());
        assertThatThrownBy(() -> socket.rejection.get(5, TimeUnit.SECONDS))
                .hasMessageContaining("403");

        for (StompHeaders csrf : List.of(new StompHeaders(), LiveSocket.csrf("wrong"))) {
            LiveSocket noToken = LiveSocket.tryOpen(browser, new WebSocketHttpHeaders(), csrf);
            assertThat(noToken.rejection).succeedsWithin(Duration.ofSeconds(5));
            assertThat(noToken.rejection.join()).isEqualTo("FORBIDDEN");
        }
    }

    // 배포에서는 로드밸런서가 HTTPS를 풀어 http로 넘긴다. 원래 주소를 못 알아보면 우리 화면의 연결까지 거부한다.
    @Test
    @DisplayName("T-10 로드밸런서 뒤에서도 우리 화면은 연결된다")
    void acceptsOurSiteBehindLoadBalancer() {
        Browser browser = Browser.visit(port);
        WebSocketHttpHeaders forwarded = new WebSocketHttpHeaders();
        forwarded.setOrigin("https://localhost");
        forwarded.set("X-Forwarded-Proto", "https");
        forwarded.set("X-Forwarded-Port", "443");

        LiveSocket socket = LiveSocket.tryOpen(browser, forwarded, LiveSocket.csrf(browser.csrf()));

        LiveSocket.pause(1_000);
        assertThat(socket.rejection).isNotDone();
        assertThat(socket.isConnected()).isTrue();
    }
}
