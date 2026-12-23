package com.tcomuse.global.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import java.lang.reflect.Type;
import java.net.HttpCookie;
import java.security.Principal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Controller;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** 서버를 실제로 켜고, 실제 로그인 쿠키로 접속해 확인한다. Docker가 없는 PC에서는 건너뛰고 CI에서 실행한다. */
@SpringBootTest(
        webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = {
            "management.server.port=0",
            "app.test-accounts.password=" + WebSocketTest.PASSWORD
        })
@Import(WebSocketTest.EchoChat.class)
@Testcontainers(disabledWithoutDocker = true)
class WebSocketTest {

    static final String PASSWORD = "only-for-this-test";
    private static final String HOST = "showhost@tcomuse.test";
    private static final String VIEWER = "buyer@tcomuse.test";
    private static final String CSRF_HEADER = "X-XSRF-TOKEN";

    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    // 로컬·배포 Redis와 같은 알림 설정. 이것이 없으면 로그아웃해도 연결이 닫히지 않는다 (ADR-0008).
    @Container
    @ServiceConnection(name = "redis")
    static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:7-alpine")
                    .withCommand("redis-server", "--notify-keyspace-events", "Egx")
                    .withExposedPorts(6379);

    /** 채팅 기능(#99)을 흉내 낸다. 받은 글을 그 방송의 모두에게 보낸다. */
    @Controller
    static class EchoChat {
        @Autowired RealtimePublisher publisher;

        @MessageMapping("/broadcast/{id}/chat")
        void chat(@DestinationVariable long id, Map<String, String> body, Principal sender) {
            publisher.toChat(
                    RealtimeMessage.of(
                            "CHAT_MESSAGE",
                            id,
                            Map.of("memberId", sender.getName(), "message", body.get("message"))));
        }
    }

    @LocalServerPort int port;
    @Autowired RealtimePublisher publisher;
    @Autowired TestRestTemplate http;

    private WebSocketStompClient client;
    private ThreadPoolTaskScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new ThreadPoolTaskScheduler();
        scheduler.initialize();
        client = new WebSocketStompClient(new StandardWebSocketClient());
        client.setMessageConverter(new MappingJackson2MessageConverter());
        client.setTaskScheduler(scheduler);
    }

    @AfterEach
    void tearDown() {
        client.stop();
        scheduler.shutdown();
    }

    @Test
    void chatReachesEveryViewerOfThatBroadcastOnly() throws Exception {
        Connection sender = connect(login(VIEWER));
        Connection anonymous = connect(visit());
        Connection otherBroadcast = connect(visit());
        var senderInbox = sender.subscribe("/sub/broadcast/42/chat");
        var anonymousInbox = anonymous.subscribe("/sub/broadcast/42/chat");
        var otherInbox = otherBroadcast.subscribe("/sub/broadcast/43/chat");

        sender.session.send("/pub/broadcast/42/chat", Map.of("message", "안녕하세요"));

        for (var inbox : List.of(senderInbox, anonymousInbox)) {
            JsonNode received = inbox.poll(5, TimeUnit.SECONDS);
            assertThat(received).isNotNull();
            assertThat(received.path("type").asText()).isEqualTo("CHAT_MESSAGE");
            assertThat(received.path("broadcastId").asLong()).isEqualTo(42);
            assertThat(received.path("timestamp").asText()).endsWith("Z");
            assertThat(received.at("/data/message").asText()).isEqualTo("안녕하세요");
        }
        assertThat(otherInbox.poll(300, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    void personalWarningReachesOnlyThatMember() throws Exception {
        Browser host = login(HOST);
        var hostInbox = connect(host).subscribe("/user/queue/alerts");
        var viewerInbox = connect(login(VIEWER)).subscribe("/user/queue/alerts");

        publisher.toMember(
                host.memberId(),
                RealtimeMessage.of("HOST_WARNING", 42, Map.of("reason", "의약품 오인")));

        JsonNode received = hostInbox.poll(5, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.path("type").asText()).isEqualTo("HOST_WARNING");
        assertThat(viewerInbox.poll(300, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    void tellsTheClientWhoItIsConnectedAs() throws Exception {
        Browser host = login(HOST);

        assertThat(connect(host).handler.userName()).isEqualTo(String.valueOf(host.memberId()));
        assertThat(connect(visit()).handler.userName()).isNull();
    }

    @Test
    void logoutClosesOnlyTheConnectionsOfThatSession() throws Exception {
        Browser loggedOut = login(HOST);
        Browser otherDevice = login(HOST);
        Connection closed = connect(loggedOut);
        Connection kept = connect(otherDevice);

        assertThat(post("/api/auth/logout", loggedOut, Map.of()).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        closed.handler.lost.get(5, TimeUnit.SECONDS);
        assertThat(kept.session.isConnected()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/sub/broadcast/*/alerts",
                "/sub/**",
                "/sub/broadcast/42/chat/extra",
                "/sub/broadcast/42/host",
                "/sub/admin/alerts",
                "/queue/alerts",
                "/queue/alerts-user7",
                "/user/7/queue/alerts",
                "/topic/anything"
            })
    void rejectsSubscribingToAnyOtherAddress(String destination) throws Exception {
        Connection connection = connect(login(VIEWER));
        connection.session.subscribe(destination, connection.handler);
        assertThat(connection.rejection.get(5, TimeUnit.SECONDS)).isEqualTo("FORBIDDEN");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/sub/broadcast/42/alerts",
                "/user/7/queue/alerts",
                "/queue/alerts",
                "/pub/broadcast/42/warning"
            })
    void rejectsSendingFakeAlerts(String destination) throws Exception {
        Connection connection = connect(login(VIEWER));
        connection.session.send(destination, Map.of("type", "HOST_WARNING"));
        assertThat(connection.rejection.get(5, TimeUnit.SECONDS)).isEqualTo("FORBIDDEN");
    }

    @Test
    void anonymousCannotChatOrReadPersonalAlerts() throws Exception {
        Connection chat = connect(visit());
        chat.session.send("/pub/broadcast/42/chat", Map.of("message", "x"));
        assertThat(chat.rejection.get(5, TimeUnit.SECONDS)).isEqualTo("UNAUTHORIZED");

        Connection alerts = connect(visit());
        alerts.session.subscribe("/user/queue/alerts", alerts.handler);
        assertThat(alerts.rejection.get(5, TimeUnit.SECONDS)).isEqualTo("UNAUTHORIZED");
    }

    @Test
    void rejectsConnectionFromAnotherSite() {
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        headers.setOrigin("https://evil.example");
        assertThatThrownBy(() ->
                        client.connectAsync(url(), headers, new Handler()).get(5, TimeUnit.SECONDS))
                .hasMessageContaining("403");
    }

    // 배포에서는 로드밸런서가 HTTPS를 풀어 http로 넘긴다. 원래 주소를 못 알아보면 우리 화면의 연결까지 거부한다.
    @Test
    void acceptsOurOwnHttpsSiteBehindTheLoadBalancer() throws Exception {
        Browser viewer = visit();
        WebSocketHttpHeaders headers = cookieHeader(viewer);
        headers.setOrigin("https://localhost");
        headers.set("X-Forwarded-Proto", "https");
        headers.set("X-Forwarded-Port", "443");

        StompSession session =
                client.connectAsync(url(), headers, csrfHeader(viewer), new Handler())
                        .get(5, TimeUnit.SECONDS);

        assertThat(session.isConnected()).isTrue();
    }

    @Test
    void rejectsConnectWithoutTheRightCsrfToken() throws Exception {
        Browser host = login(HOST);
        for (StompHeaders headers : List.of(new StompHeaders(), csrfHeader("wrong"))) {
            Handler handler = new Handler();
            client.connectAsync(url(), cookieHeader(host), headers, handler);
            assertThat(handler.rejection.get(5, TimeUnit.SECONDS)).isEqualTo("FORBIDDEN");
        }
    }

    private String url() {
        return "ws://localhost:" + port + "/ws";
    }

    /** 브라우저 하나가 가진 쿠키. 로그인하지 않았으면 회원 번호가 없다. */
    private record Browser(Map<String, String> cookies, Long memberId) {}

    private Browser visit() {
        ResponseEntity<JsonNode> response = http.getForEntity("/api/health", JsonNode.class);
        return new Browser(keepCookies(Map.of(), response), null);
    }

    private Browser login(String email) {
        Browser visitor = visit();
        ResponseEntity<JsonNode> response =
                post("/api/auth/login", visitor, Map.of("email", email, "password", PASSWORD));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return new Browser(
                keepCookies(visitor.cookies, response), response.getBody().at("/data/id").asLong());
    }

    private ResponseEntity<JsonNode> post(String path, Browser browser, Map<String, String> form) {
        HttpHeaders headers = new HttpHeaders();
        headers.putAll(cookieHeader(browser));
        headers.set(CSRF_HEADER, browser.cookies.get("XSRF-TOKEN"));
        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        form.forEach(body::add);
        return http.exchange(
                path, HttpMethod.POST, new HttpEntity<>(body, headers), JsonNode.class);
    }

    // 로그인 응답은 이전 CSRF 쿠키를 지운 뒤 새 쿠키를 준다. 브라우저처럼 마지막 값을 남긴다.
    private static Map<String, String> keepCookies(
            Map<String, String> before, ResponseEntity<?> response) {
        Map<String, String> cookies = new HashMap<>(before);
        response.getHeaders()
                .getOrEmpty(HttpHeaders.SET_COOKIE)
                .forEach(line ->
                        HttpCookie.parse(line)
                                .forEach(c -> cookies.put(c.getName(), c.getValue())));
        return cookies;
    }

    private static WebSocketHttpHeaders cookieHeader(Browser browser) {
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        String cookies =
                browser.cookies.entrySet().stream()
                        .map(cookie -> cookie.getKey() + "=" + cookie.getValue())
                        .collect(Collectors.joining("; "));
        headers.set(HttpHeaders.COOKIE, cookies);
        return headers;
    }

    private static StompHeaders csrfHeader(Browser browser) {
        return csrfHeader(browser.cookies.get("XSRF-TOKEN"));
    }

    private static StompHeaders csrfHeader(String token) {
        StompHeaders headers = new StompHeaders();
        headers.add(CSRF_HEADER, token);
        return headers;
    }

    private Connection connect(Browser browser) throws Exception {
        Handler handler = new Handler();
        StompSession session =
                client.connectAsync(url(), cookieHeader(browser), csrfHeader(browser), handler)
                        .get(5, TimeUnit.SECONDS);
        // 서버가 CONNECTED를 다 보내기 전에 거부하면 이유(ERROR)는 못 받고 연결만 닫힐 수 있다.
        Thread.sleep(100);
        return new Connection(session, handler, handler.rejection);
    }

    private record Connection(
            StompSession session, Handler handler, CompletableFuture<String> rejection) {

        /** 구독이 서버에 등록될 때까지 잠시 기다린다. 내장 브로커는 구독 완료를 알려 주지 않는다. */
        BlockingQueue<JsonNode> subscribe(String destination) throws InterruptedException {
            BlockingQueue<JsonNode> inbox = new LinkedBlockingQueue<>();
            session.subscribe(
                    destination,
                    new StompFrameHandler() {
                        @Override
                        public Type getPayloadType(StompHeaders headers) {
                            return JsonNode.class;
                        }

                        @Override
                        public void handleFrame(StompHeaders headers, Object payload) {
                            inbox.add((JsonNode) payload);
                        }
                    });
            Thread.sleep(300);
            return inbox;
        }
    }

    private static class Handler extends StompSessionHandlerAdapter {
        final CompletableFuture<String> rejection = new CompletableFuture<>();
        final CompletableFuture<Void> lost = new CompletableFuture<>();
        private StompHeaders connected;

        String userName() {
            return connected.getFirst("user-name");
        }

        @Override
        public void afterConnected(StompSession session, StompHeaders headers) {
            connected = headers;
        }

        @Override
        public void handleTransportError(StompSession session, Throwable ex) {
            lost.complete(null);
        }

        @Override
        public void handleFrame(StompHeaders headers, Object payload) {
            // ERROR 프레임은 구독이 아니라 연결의 처리기로 온다.
            rejection.complete(headers.getFirst("message"));
        }

        @Override
        public void handleException(
                StompSession session,
                StompCommand command,
                StompHeaders headers,
                byte[] payload,
                Throwable ex) {
            rejection.completeExceptionally(ex);
        }
    }
}
