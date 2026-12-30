package com.tcomuse.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.broadcast.Broadcast;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import com.tcomuse.support.LiveSocket;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;

/** 두 화면을 실제로 이어, 한 사람이 쓴 글이 누구에게 어떻게 뜨는지 본다. */
@IntegrationTest
class ChatTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private StringRedisTemplate redis;

    private long buyerId;
    private Browser buyer;
    private Broadcast broadcast;

    @BeforeEach
    void setUp() {
        buyerId = fixtures.member(Role.BUYER);
        buyer = Browser.as(port, buyerId);
        broadcast = live();
    }

    @Test
    @DisplayName("T-28 채팅은 그 방송을 보는 모두에게 뜨고, 다른 방송에는 섞이지 않는다")
    void reachesOnlyThatBroadcast() throws Exception {
        Broadcast other = live();
        LiveSocket writer = buyer.connect();
        var mine = writer.listenBroadcast(broadcast.getId());
        var visitor = Browser.visit(port).connect().listenBroadcast(broadcast.getId());
        var elsewhere = Browser.visit(port).connect().listenBroadcast(other.getId());

        writer.send(chat(broadcast), message(UUID.randomUUID(), "  세탁기 돌려도 돼요?  "));

        for (var inbox : List.of(mine, visitor)) {
            JsonNode news = LiveSocket.next(inbox);
            assertThat(news.path("type").asText()).isEqualTo("CHAT_MESSAGES");
            JsonNode chat = news.at("/data/chats/0");
            assertThat(chat.path("body").asText()).isEqualTo("세탁기 돌려도 돼요?");
            assertThat(chat.path("nickname").asText()).isEqualTo(Fixtures.nicknameOf(buyerId));
            assertThat(chat.path("offsetMs").asLong()).isBetween(200_000L, 260_000L);
            assertThat(chat.has("clientId")).isFalse();
        }
        assertThat(elsewhere.poll(300, TimeUnit.MILLISECONDS)).isNull();
        assertThat(bodies(broadcast)).containsExactly("세탁기 돌려도 돼요?");
        assertThat(bodies(other)).isEmpty();
    }

    @Test
    @DisplayName("T-28 나중에 들어온 사람은 최근 50개를 오래된 글부터 읽는다")
    void latecomerReadsRecent() {
        var inbox = buyer.connect().listenBroadcast(broadcast.getId());
        LiveSocket writer = null;
        for (int i = 1; i <= 51; i++) {
            // 한 사람이 이어서 쓰면 도배로 막힌다.
            if (i % 5 == 1) {
                writer = Browser.as(port, fixtures.member(Role.BUYER)).connect();
            }
            writer.send(chat(broadcast), message(UUID.randomUUID(), "글 " + i));
            chats(inbox, 1);
        }

        assertThat(bodies(broadcast)).hasSize(50).startsWith("글 2").endsWith("글 51");
        assertThat(Browser.visit(port).get("/api/broadcasts/999999999/chats").status())
                .isEqualTo(404);
    }

    @Test
    @DisplayName("T-29 같은 번호로 다시 보내면 쓴 사람만 올라갔다는 답을 다시 받고, 글은 하나만 남는다")
    void resend() throws Exception {
        LiveSocket writer = buyer.connect();
        var notices = writer.listen("/user/queue/notices");
        var inbox = writer.listenBroadcast(broadcast.getId());
        UUID clientId = UUID.randomUUID();

        writer.send(chat(broadcast), message(clientId, "하나"));
        writer.send(chat(broadcast), message(clientId, "하나"));

        JsonNode sent = chats(inbox, 1).getFirst();
        for (int i = 0; i < 2; i++) {
            JsonNode accepted = LiveSocket.next(notices);
            assertThat(accepted.path("type").asText()).isEqualTo("CHAT_ACCEPTED");
            assertThat(accepted.at("/data/clientId").asText()).isEqualTo(clientId.toString());
            assertThat(accepted.at("/data/chat")).isEqualTo(sent);
        }
        assertThat(inbox.poll(500, TimeUnit.MILLISECONDS)).isNull();
        assertThat(bodies(broadcast)).containsExactly("하나");
    }

    @Test
    @DisplayName("T-29 최근 글을 읽으면 내가 쓴 글에만 번호가 있다")
    void onlyWriterReadsClientId() {
        LiveSocket writer = buyer.connect();
        var inbox = writer.listenBroadcast(broadcast.getId());
        UUID clientId = UUID.randomUUID();
        writer.send(chat(broadcast), message(clientId, "하나"));
        chats(inbox, 1);

        String recent = "/api/broadcasts/" + broadcast.getId() + "/chats";
        assertThat(buyer.get(recent).data().at("/0/clientId").asText())
                .isEqualTo(clientId.toString());
        for (Browser other :
                List.of(Browser.as(port, fixtures.member(Role.BUYER)), Browser.visit(port))) {
            JsonNode chat = other.get(recent).data().path(0);
            assertThat(chat.path("body").asText()).isEqualTo("하나");
            assertThat(chat.path("clientId").isNull()).isTrue();
        }
    }

    @Test
    @DisplayName("T-29 다른 방송에 쓴 글의 번호를 다시 쓰면 어디에도 뜨지 않는다")
    void sameNumberInAnotherBroadcast() throws Exception {
        Broadcast other = live();
        LiveSocket writer = buyer.connect();
        var notices = writer.listen("/user/queue/notices");
        var here = writer.listenBroadcast(broadcast.getId());
        var elsewhere = writer.listenBroadcast(other.getId());
        UUID clientId = UUID.randomUUID();

        writer.send(chat(broadcast), message(clientId, "이 방송에만"));
        LiveSocket.next(here);
        assertThat(LiveSocket.next(notices).path("type").asText()).isEqualTo("CHAT_ACCEPTED");
        writer.send(chat(other), message(clientId, "이 방송에만"));

        assertThat(code(LiveSocket.next(notices))).isEqualTo("IDEMPOTENCY_KEY_REUSED");
        assertThat(elsewhere.poll(300, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    @DisplayName("T-30 올라가지 않은 글은 쓴 사람에게만 까닭을 알린다")
    void rejected() throws Exception {
        LiveSocket writer = buyer.connect();
        var notices = writer.listen("/user/queue/notices");
        var others =
                Browser.as(port, fixtures.member(Role.BUYER))
                        .connect()
                        .listen("/user/queue/notices");
        UUID clientId = UUID.randomUUID();

        writer.send(chat(broadcast), message(clientId, "   "));
        JsonNode blank = LiveSocket.next(notices);
        assertThat(blank.path("type").asText()).isEqualTo("CHAT_REJECTED");
        assertThat(blank.at("/data/clientId").asText()).isEqualTo(clientId.toString());
        assertThat(code(blank)).isEqualTo("VALIDATION_ERROR");

        writer.send(chat(broadcast), message(clientId, "가".repeat(201)));
        assertThat(code(LiveSocket.next(notices))).isEqualTo("VALIDATION_ERROR");

        end(broadcast);
        writer.send(chat(broadcast), message(clientId, "끝난 뒤"));
        assertThat(code(LiveSocket.next(notices))).isEqualTo("INVALID_STATE");

        assertThat(others.poll(300, TimeUnit.MILLISECONDS)).isNull();
        assertThat(bodies(broadcast)).isEmpty();
    }

    @Test
    @DisplayName("T-30 로그인하지 않으면 읽기만 하고 쓰지 못한다")
    void visitorCannotWrite() throws Exception {
        LiveSocket visitor = Browser.visit(port).connect();
        visitor.listenBroadcast(broadcast.getId());

        visitor.send(chat(broadcast), message(UUID.randomUUID(), "안녕하세요"));

        assertThat(visitor.rejection.get(5, TimeUnit.SECONDS)).isEqualTo("UNAUTHORIZED");
        assertThat(bodies(broadcast)).isEmpty();
    }

    @Test
    @DisplayName("T-162 도배하면 그 글은 어디에도 남지 않고, 쓴 사람에게만 까닭과 남은 시간을 알린다")
    void flood() throws Exception {
        LiveSocket writer = buyer.connect();
        var notices = writer.listen("/user/queue/notices");
        LiveSocket other = Browser.as(port, fixtures.member(Role.BUYER)).connect();
        var everyone = other.listenBroadcast(broadcast.getId());
        for (int i = 0; i < 2; i++) {
            writer.send(chat(broadcast), message(UUID.randomUUID(), "사세요"));
            JsonNode accepted = LiveSocket.next(notices);
            assertThat(accepted.path("type").asText()).isEqualTo("CHAT_ACCEPTED");
        }
        chats(everyone, 2);
        UUID third = UUID.randomUUID();

        writer.send(chat(broadcast), message(third, "사세요"));

        JsonNode rejected = LiveSocket.next(notices);
        assertThat(rejected.path("type").asText()).isEqualTo("CHAT_REJECTED");
        assertThat(rejected.at("/data/clientId").asText()).isEqualTo(third.toString());
        assertThat(code(rejected)).isEqualTo("CHAT_REPEATED");
        assertThat(rejected.at("/data/retryAfterSeconds").asInt()).isEqualTo(10);
        assertThat(rejected.at("/data/warning").toString())
                .isEqualTo("{\"count\":1,\"limit\":3,\"nextRestSeconds\":60}");
        assertThat(everyone.poll(500, TimeUnit.MILLISECONDS)).isNull();
        assertThat(bodies(broadcast)).containsExactly("사세요", "사세요");

        other.send(chat(broadcast), message(UUID.randomUUID(), "사세요"));
        assertThat(chats(everyone, 1).getFirst().path("body").asText()).isEqualTo("사세요");
    }

    @Test
    @DisplayName("T-166 경고를 여섯 번 받고 또 도배하면 이 방송에서는 못 쓰고, 다른 방송에서는 쓴다")
    void banned() throws Exception {
        long memberId = fixtures.member(Role.BUYER);
        redis.opsForValue().set(FloodGuard.key(memberId, "warnings:" + broadcast.getId()), "6");
        LiveSocket writer = Browser.as(port, memberId).connect();
        var notices = writer.listen("/user/queue/notices");
        for (int i = 0; i < 2; i++) {
            writer.send(chat(broadcast), message(UUID.randomUUID(), "사세요"));
            assertThat(LiveSocket.next(notices).path("type").asText()).isEqualTo("CHAT_ACCEPTED");
        }

        for (String body : List.of("사세요", "이제 안 그럴게요")) {
            writer.send(chat(broadcast), message(UUID.randomUUID(), body));
            JsonNode rejected = LiveSocket.next(notices);
            assertThat(code(rejected)).isEqualTo("CHAT_BANNED");
            assertThat(rejected.at("/data/retryAfterSeconds").isNull()).isTrue();
            assertThat(rejected.at("/data/warning").isNull()).isTrue();
        }
        assertThat(bodies(broadcast)).containsExactly("사세요", "사세요");

        Broadcast another = live();
        writer.send(chat(another), message(UUID.randomUUID(), "안녕하세요"));
        assertThat(LiveSocket.next(notices).path("type").asText()).isEqualTo("CHAT_ACCEPTED");
        assertThat(bodies(another)).containsExactly("안녕하세요");
    }

    @Test
    @DisplayName("T-44 욕설이 든 글은 저장되지 않고 막은 사실만 남으며, 쓴 사람에게만 까닭을 알린다")
    void profanity() throws Exception {
        LiveSocket writer = buyer.connect();
        var notices = writer.listen("/user/queue/notices");
        LiveSocket other = Browser.as(port, fixtures.member(Role.BUYER)).connect();
        var others = other.listen("/user/queue/notices");
        var everyone = other.listenBroadcast(broadcast.getId());
        UUID clientId = UUID.randomUUID();

        // 같은 글을 다시 보내도 새어 나가지 않는다.
        for (int i = 0; i < 2; i++) {
            writer.send(chat(broadcast), message(clientId, "아 시발 비싸네"));
            JsonNode notice = LiveSocket.next(notices);
            assertThat(notice.path("type").asText()).isEqualTo("CHAT_REJECTED");
            assertThat(notice.at("/data/clientId").asText()).isEqualTo(clientId.toString());
            assertThat(code(notice)).isEqualTo("PROFANITY");
        }

        assertThat(everyone.poll(300, TimeUnit.MILLISECONDS)).isNull();
        assertThat(others.poll(300, TimeUnit.MILLISECONDS)).isNull();
        assertThat(
                        jdbc.sql("SELECT count(*) FROM chat_messages WHERE broadcast_id = :id")
                                .param("id", broadcast.getId())
                                .query(Long.class)
                                .single())
                .isZero();
        assertThat(
                        jdbc.sql(
                                        """
                                        SELECT count(*) FROM broadcast_events
                                        WHERE broadcast_id = :id AND type = 'CHAT_BLOCKED'
                                          AND member_id IS NOT NULL
                                          AND offset_ms BETWEEN 200000 AND 260000
                                        """)
                                .param("id", broadcast.getId())
                                .query(Long.class)
                                .single())
                .isEqualTo(2);

        writer.send(chat(broadcast), message(UUID.randomUUID(), "혹시 발송 언제 돼요?"));
        assertThat(chats(everyone, 1).getFirst().path("body").asText()).isEqualTo("혹시 발송 언제 돼요?");
    }

    @Test
    @DisplayName("T-200 줄을 나눠 쓴 욕은 마지막 줄이 올라가지 않는다. 다른 사람과 다른 방송의 글과는 잇지 않는다")
    void profanityAcrossLines() throws Exception {
        LiveSocket writer = buyer.connect();
        var notices = writer.listen("/user/queue/notices");
        LiveSocket other = Browser.as(port, fixtures.member(Role.BUYER)).connect();
        var others = other.listen("/user/queue/notices");
        UUID first = UUID.randomUUID();

        writer.send(chat(broadcast), message(first, "놈들"));
        assertThat(LiveSocket.next(notices).path("type").asText()).isEqualTo("CHAT_ACCEPTED");
        writer.send(chat(broadcast), message(UUID.randomUUID(), "미친"));
        assertThat(LiveSocket.next(notices).path("type").asText()).isEqualTo("CHAT_ACCEPTED");

        // 답을 놓쳐 다시 보낸 글을 뒤에 쓴 글과 이으면, 이미 올라간 글을 거절했다고 알리게 된다.
        writer.send(chat(broadcast), message(first, "놈들"));
        assertThat(LiveSocket.next(notices).path("type").asText()).isEqualTo("CHAT_ACCEPTED");

        writer.send(chat(broadcast), message(UUID.randomUUID(), "놈아 ㅋㅋ"));
        assertThat(code(LiveSocket.next(notices))).isEqualTo("PROFANITY");

        other.send(chat(broadcast), message(UUID.randomUUID(), "놈아 ㅋㅋ"));
        assertThat(LiveSocket.next(others).path("type").asText()).isEqualTo("CHAT_ACCEPTED");
        writer.send(chat(live()), message(UUID.randomUUID(), "놈이네"));
        assertThat(LiveSocket.next(notices).path("type").asText()).isEqualTo("CHAT_ACCEPTED");
        assertThat(bodies(broadcast)).containsExactly("놈들", "미친", "놈아 ㅋㅋ");
    }

    @Test
    @DisplayName("T-200 쓴 순서대로만 잇는다")
    void joinsLinesInOrder() throws Exception {
        LiveSocket writer = buyer.connect();
        var notices = writer.listen("/user/queue/notices");
        for (String line : List.of("놈들", "미친", "네")) {
            writer.send(chat(broadcast), message(UUID.randomUUID(), line));
            assertThat(LiveSocket.next(notices).path("type").asText()).isEqualTo("CHAT_ACCEPTED");
        }
    }

    @Test
    @DisplayName("T-200 10초가 지난 글과는 잇지 않는다")
    void forgetsOldLines() throws Exception {
        LiveSocket writer = buyer.connect();
        var notices = writer.listen("/user/queue/notices");
        writer.send(chat(broadcast), message(UUID.randomUUID(), "미친"));
        assertThat(LiveSocket.next(notices).path("type").asText()).isEqualTo("CHAT_ACCEPTED");

        makeOlder(broadcast, 8);
        writer.send(chat(broadcast), message(UUID.randomUUID(), "놈들"));
        assertThat(code(LiveSocket.next(notices))).isEqualTo("PROFANITY");

        makeOlder(broadcast, 2);
        writer.send(chat(broadcast), message(UUID.randomUUID(), "놈들"));
        assertThat(LiveSocket.next(notices).path("type").asText()).isEqualTo("CHAT_ACCEPTED");
    }

    private void makeOlder(Broadcast target, int seconds) {
        jdbc.sql(
                        """
                        UPDATE chat_messages SET sent_at = sent_at - make_interval(secs => :seconds)
                        WHERE broadcast_id = :id
                        """)
                .param("seconds", seconds)
                .param("id", target.getId())
                .update();
    }

    /** 글이 {@code count}개 올 때까지 소식을 받는다. 몇 개씩 묶여 오는지는 때에 따라 다르다. */
    private static List<JsonNode> chats(BlockingQueue<JsonNode> inbox, int count) {
        List<JsonNode> chats = new ArrayList<>();
        while (chats.size() < count) {
            LiveSocket.next(inbox).at("/data/chats").forEach(chats::add);
        }
        assertThat(chats).hasSize(count);
        return chats;
    }

    @Test
    @DisplayName("T-140 전화번호는 쓴 사람에게도 가려져 보이고, 원래 글은 DB에 남지 않는다")
    void personalInfo() throws Exception {
        LiveSocket writer = buyer.connect();
        var notices = writer.listen("/user/queue/notices");
        var mine = writer.listenBroadcast(broadcast.getId());
        var everyone = Browser.visit(port).connect().listenBroadcast(broadcast.getId());
        UUID clientId = UUID.randomUUID();
        String masked = "18000원 두 개요 ***-****-****";

        // 답을 놓쳐 다시 보냈을 때 받는 글도 가려져야 한다.
        for (int i = 0; i < 2; i++) {
            writer.send(chat(broadcast), message(clientId, "18000원 두 개요 010-1234-5678"));
            JsonNode accepted = LiveSocket.next(notices);
            assertThat(accepted.path("type").asText()).isEqualTo("CHAT_ACCEPTED");
            assertThat(accepted.at("/data/chat/body").asText()).isEqualTo(masked);
        }
        for (var inbox : List.of(mine, everyone)) {
            assertThat(chats(inbox, 1).getFirst().path("body").asText()).isEqualTo(masked);
        }
        assertThat(bodies(broadcast)).containsExactly(masked);
        assertThat(
                        jdbc.sql("SELECT body FROM chat_messages WHERE broadcast_id = :id")
                                .param("id", broadcast.getId())
                                .query(String.class)
                                .list())
                .containsExactly(masked);
    }

    private Broadcast live() {
        return fixtures.liveBroadcast(Instant.now().minusSeconds(200));
    }

    // 끝내기 자체는 BroadcastHostTest가 본다. 여기서는 끝난 상태만 필요하다.
    private void end(Broadcast target) {
        jdbc.sql(
                        """
                        UPDATE broadcasts SET status = 'ENDED', ended_at = now(), end_reason = 'HOST'
                        WHERE id = :id
                        """)
                .param("id", target.getId())
                .update();
    }

    private List<String> bodies(Broadcast target) {
        return Browser.visit(port)
                .get("/api/broadcasts/" + target.getId() + "/chats")
                .data()
                .findValuesAsText("body");
    }

    private static String code(JsonNode notice) {
        return notice.at("/data/code").asText();
    }

    private static String chat(Broadcast target) {
        return "/pub/broadcasts/" + target.getId() + "/chat";
    }

    private static Map<String, Object> message(UUID clientId, String body) {
        return Map.of("clientId", clientId, "body", body);
    }
}
