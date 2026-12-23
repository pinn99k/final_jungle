package com.tcomuse.global.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import java.lang.reflect.Type;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

/** 서버를 실제로 켜고 WebSocket으로 접속해 확인한다. DB는 쓰지 않는다. */
@SpringBootTest(
        classes = WebSocketTest.App.class,
        webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = "management.server.port=")
@ActiveProfiles("local")
class WebSocketTest {

    private static final String HOST = "7";
    private static final String VIEWER = "8";

    @Configuration
    @EnableAutoConfiguration(
            exclude = {
                DataSourceAutoConfiguration.class,
                HibernateJpaAutoConfiguration.class,
                FlywayAutoConfiguration.class
            })
    @ComponentScan(basePackageClasses = WebSocketConfig.class)
    static class App {}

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
        Connection sender = connect(VIEWER);
        Connection anonymous = connect(null);
        Connection otherBroadcast = connect(null);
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
        var hostInbox = connect(HOST).subscribe("/user/queue/alerts");
        var viewerInbox = connect(VIEWER).subscribe("/user/queue/alerts");

        publisher.toMember(7, RealtimeMessage.of("HOST_WARNING", 42, Map.of("reason", "의약품 오인")));

        JsonNode received = hostInbox.poll(5, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.path("type").asText()).isEqualTo("HOST_WARNING");
        assertThat(viewerInbox.poll(300, TimeUnit.MILLISECONDS)).isNull();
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
        Connection connection = connect(VIEWER);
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
        Connection connection = connect(VIEWER);
        connection.session.send(destination, Map.of("type", "HOST_WARNING"));
        assertThat(connection.rejection.get(5, TimeUnit.SECONDS)).isEqualTo("FORBIDDEN");
    }

    @Test
    void anonymousCannotChatOrReadPersonalAlerts() throws Exception {
        Connection chat = connect(null);
        chat.session.send("/pub/broadcast/42/chat", Map.of("message", "x"));
        assertThat(chat.rejection.get(5, TimeUnit.SECONDS)).isEqualTo("UNAUTHORIZED");

        Connection alerts = connect(null);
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

    private String url() {
        return "ws://localhost:" + port + "/ws";
    }

    private Connection connect(String memberId) throws Exception {
        StompHeaders headers = new StompHeaders();
        if (memberId != null) {
            headers.add(LocalStompUserInterceptor.HEADER, memberId);
        }
        Handler handler = new Handler();
        StompSession session =
                client.connectAsync(url(), new WebSocketHttpHeaders(), headers, handler)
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
