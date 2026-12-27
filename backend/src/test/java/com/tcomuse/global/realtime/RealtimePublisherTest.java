package com.tcomuse.global.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import com.tcomuse.support.LiveSocket;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 아직 소식을 보내는 플로우가 없으므로 보내는 쪽은 직접 부르고, 받는 쪽은 진짜 웹소켓으로 확인한다. */
@IntegrationTest
class RealtimePublisherTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private RealtimePublisher publisher;
    @Autowired private PlatformTransactionManager transactions;

    @Test
    @DisplayName("T-04 그 방송을 보는 모두에게 가고 다른 방송에는 가지 않는다")
    void reachesEveryoneInThatBroadcast() throws Exception {
        BlockingQueue<JsonNode> jimin = buyer().connect().listenBroadcast(701);
        BlockingQueue<JsonNode> visitor = Browser.visit(port).connect().listenBroadcast(701);
        BlockingQueue<JsonNode> elsewhere = Browser.visit(port).connect().listenBroadcast(702);

        publisher.toBroadcast(new RealtimeMessage("TEST", 701, Map.of("value", 7)));

        for (BlockingQueue<JsonNode> inbox : List.of(jimin, visitor)) {
            JsonNode news = LiveSocket.next(inbox);
            assertThat(news.path("type").asText()).isEqualTo("TEST");
            assertThat(news.path("broadcastId").asLong()).isEqualTo(701);
            assertThat(news.at("/data/value").asInt()).isEqualTo(7);
        }
        assertThat(elsewhere.poll(500, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    @DisplayName("T-04 한 사람에게 보낸 소식은 그 사람의 모든 창에만 간다")
    void reachesOnlyThatMember() throws Exception {
        long jimin = fixtures.member(Role.BUYER);
        BlockingQueue<JsonNode> phone = notices(Browser.as(port, jimin));
        BlockingQueue<JsonNode> laptop = notices(Browser.as(port, jimin));
        BlockingQueue<JsonNode> other = notices(buyer());

        publisher.toMember(jimin, new RealtimeMessage("TEST", 701, null));

        assertThat(LiveSocket.next(phone).path("type").asText()).isEqualTo("TEST");
        assertThat(LiveSocket.next(laptop).path("type").asText()).isEqualTo("TEST");
        assertThat(other.poll(500, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    @DisplayName("T-04 개인 소식을 듣기 시작했다는 답을 받았으면, 그 뒤에 보낸 소식은 빠지지 않는다")
    void noticesArriveAfterReceipt() {
        long jimin = fixtures.member(Role.BUYER);
        LiveSocket socket = Browser.as(port, jimin).connect();
        // 답이 먼저 나가는 것은 가끔만 일어나므로 여러 번 듣는다.
        for (int round = 0; round < 200; round++) {
            BlockingQueue<JsonNode> inbox = socket.listenNotices();
            publisher.toMember(jimin, new RealtimeMessage("TEST", round, null));
            assertThat(LiveSocket.next(inbox).path("broadcastId").asInt()).isEqualTo(round);
        }
    }

    @Test
    @DisplayName("T-04 저장이 끝난 뒤에 보내고, 저장하지 못했으면 보내지 않는다")
    void sendsOnlyAfterCommit() throws Exception {
        BlockingQueue<JsonNode> inbox = Browser.visit(port).connect().listenBroadcast(703);
        TransactionTemplate transaction = new TransactionTemplate(transactions);

        transaction.executeWithoutResult(status -> {
            publisher.toBroadcast(new RealtimeMessage("ROLLED_BACK", 703, null));
            status.setRollbackOnly();
        });
        JsonNode beforeCommit =
                transaction.execute(status -> {
                    publisher.toBroadcast(new RealtimeMessage("SAVED", 703, null));
                    return poll(inbox);
                });

        assertThat(beforeCommit).isNull();
        assertThat(LiveSocket.next(inbox).path("type").asText()).isEqualTo("SAVED");
    }

    private Browser buyer() {
        return Browser.as(port, fixtures.member(Role.BUYER));
    }

    private static BlockingQueue<JsonNode> notices(Browser browser) {
        return browser.connect().listen("/user/queue/notices");
    }

    private static JsonNode poll(BlockingQueue<JsonNode> inbox) {
        try {
            return inbox.poll(500, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
