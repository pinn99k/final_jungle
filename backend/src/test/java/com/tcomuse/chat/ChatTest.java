package com.tcomuse.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Broadcast;
import com.tcomuse.support.IntegrationTest;
import com.tcomuse.support.LiveSocket;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

@IntegrationTest
class ChatTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;

    private Browser host;
    private Browser buyer;
    private Broadcast broadcast;

    @BeforeEach
    void setUp() {
        host = Browser.login(port, Browser.HOST);
        buyer = Browser.login(port, Browser.BUYER);
        broadcast = live();
    }

    @Test
    @DisplayName("T-09 채팅은 그 방송을 보는 모두에게만 뜨고, 다른 방송에는 섞이지 않는다")
    void reachesOnlyThatBroadcast() throws Exception {
        Broadcast other = live();
        LiveSocket writer = buyer.connect();
        var mine = writer.listen(topic(broadcast));
        var visitor = Browser.visit(port).connect().listen(topic(broadcast));
        var elsewhere = Browser.visit(port).connect().listen(topic(other));

        writer.send(chat(broadcast), message(UUID.randomUUID(), "  세탁기 돌려도 돼요?  "));

        for (var inbox : List.of(mine, visitor)) {
            JsonNode news = LiveSocket.next(inbox);
            assertThat(news.path("type").asText()).isEqualTo("CHAT_MESSAGE");
            assertThat(news.at("/data/body").asText()).isEqualTo("세탁기 돌려도 돼요?");
            assertThat(news.at("/data/nickname").asText()).isEqualTo("구매자");
        }
        assertThat(elsewhere.poll(300, TimeUnit.MILLISECONDS)).isNull();
        assertThat(chats(other, 0)).isEmpty();
    }

    @Test
    @DisplayName("T-09 같은 글을 다시 보내도 하나만 남고, 놓친 글은 번호 뒤로 이어서 읽는다")
    void resend() {
        LiveSocket writer = buyer.connect();
        var inbox = writer.listen(topic(broadcast));
        UUID clientId = UUID.randomUUID();

        writer.send(chat(broadcast), message(clientId, "하나"));
        writer.send(chat(broadcast), message(clientId, "하나"));
        long first = LiveSocket.next(inbox).at("/data/id").asLong();
        assertThat(LiveSocket.next(inbox).at("/data/id").asLong()).isEqualTo(first);
        writer.send(chat(broadcast), message(UUID.randomUUID(), "둘"));
        LiveSocket.next(inbox);

        assertThat(chats(broadcast, 0).findValuesAsText("body")).containsExactly("하나", "둘");
        assertThat(chats(broadcast, first).findValuesAsText("body")).containsExactly("둘");
    }

    @Test
    @DisplayName("T-09 다른 방송에 쓴 글의 번호를 다시 써도 그 글이 이 방송에 뜨지 않는다")
    void sameClientIdInAnotherBroadcast() throws Exception {
        Broadcast other = live();
        LiveSocket writer = buyer.connect();
        var notices = writer.listen("/user/queue/notices");
        var elsewhere = writer.listen(topic(other));
        UUID clientId = UUID.randomUUID();

        writer.send(chat(broadcast), message(clientId, "이 방송에만"));
        writer.send(chat(other), message(clientId, "이 방송에만"));

        assertThat(LiveSocket.next(notices).at("/data/code").asText())
                .isEqualTo("IDEMPOTENCY_KEY_REUSED");
        assertThat(elsewhere.poll(300, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    @DisplayName("T-09 올라가지 않은 글은 쓴 사람에게만 까닭을 알린다")
    void rejected() throws Exception {
        LiveSocket writer = buyer.connect();
        var notices = writer.listen("/user/queue/notices");
        var others = host.connect().listen("/user/queue/notices");
        UUID clientId = UUID.randomUUID();

        writer.send(chat(broadcast), message(clientId, "   "));
        JsonNode blank = LiveSocket.next(notices);
        writer.send(chat(broadcast), message(clientId, "가".repeat(201)));
        JsonNode tooLong = LiveSocket.next(notices);
        host.post("/api/broadcasts/" + broadcast.id() + "/end");
        writer.send(chat(broadcast), message(clientId, "끝난 뒤"));
        JsonNode ended = LiveSocket.next(notices);

        assertThat(blank.path("type").asText()).isEqualTo("CHAT_REJECTED");
        assertThat(blank.at("/data/clientId").asText()).isEqualTo(clientId.toString());
        assertThat(List.of(blank, tooLong, ended))
                .extracting(notice -> notice.at("/data/code").asText())
                .containsExactly("VALIDATION_ERROR", "VALIDATION_ERROR", "INVALID_STATE");
        assertThat(others.poll(300, TimeUnit.MILLISECONDS)).isNull();
        assertThat(chats(broadcast, 0)).isEmpty();
    }

    private Broadcast live() {
        Broadcast created = fixtures.broadcast(fixtures.product(1_000, 1));
        assertThat(host.post("/api/broadcasts/" + created.id() + "/start").status()).isEqualTo(200);
        return created;
    }

    private JsonNode chats(Broadcast target, long afterId) {
        return Browser.visit(port)
                .get("/api/broadcasts/" + target.id() + "/chats?afterId=" + afterId)
                .data();
    }

    private static String topic(Broadcast target) {
        return "/sub/broadcasts/" + target.id();
    }

    private static String chat(Broadcast target) {
        return "/pub/broadcasts/" + target.id() + "/chat";
    }

    private static Map<String, Object> message(UUID clientId, String body) {
        return Map.of("clientId", clientId, "body", body);
    }
}
