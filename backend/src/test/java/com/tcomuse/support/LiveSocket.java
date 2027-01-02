package com.tcomuse.support;

import com.fasterxml.jackson.databind.JsonNode;
import java.lang.reflect.Type;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.springframework.http.HttpHeaders;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

/** 브라우저 하나가 이은 웹소켓. */
public final class LiveSocket {

    // 답을 기다리다 포기하는 시계. 이것이 없으면 듣기 시작을 확인할 수 없다.
    private static final TaskScheduler SCHEDULER = scheduler();

    /** 거부당한 이유. 서버는 이유를 알리고 연결을 끊는다. */
    public final CompletableFuture<String> rejection = new CompletableFuture<>();

    /** 연결이 끊기면 끝난다. */
    public final CompletableFuture<Void> closed = new CompletableFuture<>();

    // 채팅이나 주문이 없어도 도착하는 주기적인 집계는 조작 결과와 별도로 검증한다.
    public final BlockingQueue<JsonNode> viewerCounts = new LinkedBlockingQueue<>();

    private StompSession session;

    private LiveSocket() {}

    static LiveSocket open(Browser browser) {
        WebSocketHttpHeaders cookie = new WebSocketHttpHeaders();
        cookie.set(HttpHeaders.COOKIE, browser.cookieHeader());
        LiveSocket socket = new LiveSocket();
        try {
            socket.session =
                    socket.connect(browser.port(), cookie, csrf(browser.csrf()))
                            .get(5, TimeUnit.SECONDS);
            // 서버가 연결 답을 다 보내기 전에 거부하면 이유는 못 받고 연결만 닫힐 수 있다.
            Thread.sleep(100);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return socket;
    }

    /** 연결되지 않는 것을 확인할 때 쓴다. */
    public static LiveSocket tryOpen(
            Browser browser, WebSocketHttpHeaders extra, StompHeaders headers) {
        extra.set(HttpHeaders.COOKIE, browser.cookieHeader());
        LiveSocket socket = new LiveSocket();
        socket.connect(browser.port(), extra, headers)
                .whenComplete((session, failure) -> {
                    if (failure != null) {
                        socket.rejection.completeExceptionally(failure);
                    }
                });
        return socket;
    }

    public static StompHeaders csrf(String token) {
        StompHeaders headers = new StompHeaders();
        headers.add("X-XSRF-TOKEN", token);
        return headers;
    }

    /** 듣기가 시작됐다는 서버의 답을 받은 뒤에 돌아온다. */
    public BlockingQueue<JsonNode> listenBroadcast(long broadcastId) {
        return listenAfterReceipt("/sub/broadcasts/" + broadcastId);
    }

    /** 나에게만 오는 소식을 듣는다. 듣기가 시작됐다는 서버의 답을 받은 뒤에 돌아온다. */
    public BlockingQueue<JsonNode> listenNotices() {
        return listenAfterReceipt("/user/queue/notices");
    }

    private BlockingQueue<JsonNode> listenAfterReceipt(String destination) {
        BlockingQueue<JsonNode> inbox = new LinkedBlockingQueue<>();
        CompletableFuture<Void> started = new CompletableFuture<>();
        StompHeaders headers = new StompHeaders();
        headers.setDestination(destination);
        headers.setReceipt(UUID.randomUUID().toString());
        session.subscribe(
                        headers,
                        new Inbox(
                                inbox,
                                destination.startsWith("/sub/broadcasts/") ? viewerCounts : null))
                .addReceiptTask(() -> started.complete(null));
        try {
            started.get(5, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new AssertionError("듣기가 시작됐다는 답이 오지 않았다", e);
        }
        return inbox;
    }

    /** 방송 말고 다른 주소를 듣는다. 이때는 시작됐다는 답이 없어 잠시 기다린다. */
    public BlockingQueue<JsonNode> listen(String destination) {
        BlockingQueue<JsonNode> inbox = new LinkedBlockingQueue<>();
        session.subscribe(destination, new Inbox(inbox, null));
        pause(300);
        return inbox;
    }

    public void send(String destination, Object body) {
        session.send(destination, body);
    }

    public boolean isConnected() {
        return session != null && session.isConnected();
    }

    /** 다음 소식. 5초 안에 오지 않으면 실패한다. */
    public static JsonNode next(BlockingQueue<JsonNode> inbox) {
        try {
            JsonNode message = inbox.poll(5, TimeUnit.SECONDS);
            if (message == null) {
                throw new AssertionError("소식이 5초 안에 오지 않았다");
            }
            return message;
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static TaskScheduler scheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setDaemon(true);
        scheduler.initialize();
        return scheduler;
    }

    private CompletableFuture<StompSession> connect(
            int port, WebSocketHttpHeaders handshake, StompHeaders headers) {
        WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());
        client.setMessageConverter(new MappingJackson2MessageConverter());
        client.setDefaultHeartbeat(new long[] {0, 0});
        client.setTaskScheduler(SCHEDULER);
        return client.connectAsync(
                "ws://localhost:" + port + "/ws", handshake, headers, new Handler());
    }

    private class Handler extends StompSessionHandlerAdapter {

        @Override
        public void afterConnected(StompSession connected, StompHeaders headers) {
            session = connected;
        }

        @Override
        public void handleTransportError(StompSession session, Throwable ex) {
            closed.complete(null);
        }

        @Override
        public void handleFrame(StompHeaders headers, Object payload) {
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

    private record Inbox(BlockingQueue<JsonNode> news, BlockingQueue<JsonNode> counts)
            implements StompFrameHandler {

        @Override
        public Type getPayloadType(StompHeaders headers) {
            return JsonNode.class;
        }

        @Override
        public void handleFrame(StompHeaders headers, Object payload) {
            JsonNode message = (JsonNode) payload;
            if (counts != null && "VIEWER_COUNT".equals(message.path("type").asText())) {
                counts.add(message);
            } else {
                news.add(message);
            }
        }
    }
}
