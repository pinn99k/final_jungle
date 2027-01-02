package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import com.tcomuse.support.LiveSocket;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.support.ExecutorSubscribableChannel;
import org.springframework.scheduling.TaskScheduler;

// 시험 전용 실행기를 등록하면 웹소켓이 실행기를 고르는 조건이 달라진다.
@IntegrationTest
class ViewerCountIsolationTest {
    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;

    @Autowired
    @Qualifier("viewerCountScheduler")
    private TaskScheduler viewerCounts;

    @Test
    @DisplayName("T-461-5 웹소켓 송수신은 시청자 수 집계 실행기를 쓰지 않는다")
    void separateChannelExecutors(
            @Autowired @Qualifier("clientInboundChannel") ExecutorSubscribableChannel inbound,
            @Autowired @Qualifier("clientOutboundChannel") ExecutorSubscribableChannel outbound) {
        assertThat(inbound.getExecutor()).isNotNull().isNotSameAs(viewerCounts);
        assertThat(outbound.getExecutor()).isNotNull().isNotSameAs(viewerCounts);
    }

    @Test
    @DisplayName("T-461-5 인원 집계가 멈춰도 한 방송의 채팅과 다른 방송의 좋아요가 전달된다")
    void chatAndLikesContinueDuringSlowCount() throws Exception {
        long first = fixtures.liveBroadcast(Instant.now()).getId();
        long second = fixtures.liveBroadcast(Instant.now()).getId();
        var buyer = Browser.as(port, fixtures.member(Role.BUYER));
        var writer = buyer.connect();
        var visitor = Browser.visit(port).connect();
        var chats = visitor.listenBroadcast(first);
        var likes = visitor.listenBroadcast(second);
        var started = new CompletableFuture<Void>();
        var release = new CompletableFuture<Void>();
        viewerCounts.schedule(
                () -> {
                    started.complete(null);
                    release.join();
                },
                Instant.now());
        try {
            started.get(5, TimeUnit.SECONDS);
            writer.send(
                    "/pub/broadcasts/" + first + "/chat",
                    Map.of("clientId", UUID.randomUUID(), "body", "세탁은 어떻게 해요?"));
            assertThat(buyer.put("/api/broadcasts/" + second + "/like").status()).isEqualTo(200);
            var chat = LiveSocket.next(chats);
            assertThat(chat.path("type").asText()).isEqualTo("CHAT_MESSAGES");
            assertThat(chat.at("/data/chats/0/body").asText()).isEqualTo("세탁은 어떻게 해요?");
            var like = LiveSocket.next(likes);
            assertThat(like.path("type").asText()).isEqualTo("LIKES_CHANGED");
            assertThat(like.at("/data/count").asLong()).isEqualTo(1);
        } finally {
            release.complete(null);
        }
    }
}
