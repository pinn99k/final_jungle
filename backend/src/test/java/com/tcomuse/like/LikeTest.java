package com.tcomuse.like;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.broadcast.Broadcast;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import com.tcomuse.support.LiveSocket;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

/** 여러 화면을 실제로 이어, 누른 좋아요가 누구에게 몇으로 보이는지 본다. */
@IntegrationTest
class LikeTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;

    private Browser buyer;
    private Broadcast broadcast;

    @BeforeEach
    void setUp() {
        buyer = buyer();
        broadcast = live();
    }

    @Test
    @DisplayName("T-110 누르면 그 방송을 보는 모두의 수가 바뀌고, 다른 방송은 그대로다")
    void reachesOnlyThatBroadcast() throws Exception {
        Broadcast other = live();
        Browser visitor = Browser.visit(port);
        var here = visitor.connect().listenBroadcast(broadcast.getId());
        var elsewhere = Browser.visit(port).connect().listenBroadcast(other.getId());

        assertThat(buyer.put(like(broadcast)).status()).isEqualTo(200);

        assertThat(nextCount(here)).isEqualTo(1);
        assertLikes(buyer, broadcast, 1, true);
        assertLikes(visitor, broadcast, 1, false);
        assertLikes(buyer, other, 0, false);

        buyer().put(like(broadcast));
        assertThat(nextCount(here)).isEqualTo(2);

        assertThat(buyer.delete(like(broadcast)).status()).isEqualTo(200);
        assertThat(nextCount(here)).isEqualTo(1);
        assertLikes(buyer, broadcast, 1, false);
        assertThat(elsewhere.poll(300, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    @DisplayName("T-111 같은 사람이 여러 번 한꺼번에 눌러도 하나이고, 취소를 다시 보내도 남의 좋아요는 그대로다")
    void sameRequestTwice() {
        buyer().put(like(broadcast));

        together(8, i -> buyer.put(like(broadcast)));
        assertLikes(buyer, broadcast, 2, true);

        together(8, i -> buyer.delete(like(broadcast)));
        assertLikes(buyer, broadcast, 1, false);
    }

    @Test
    @DisplayName("T-111 이미 누른 것을 다시 눌러도 지금의 수를 한 번 더 알린다")
    void repeatedRequestStillNotifies() {
        var inbox = buyer.connect().listenBroadcast(broadcast.getId());

        buyer.put(like(broadcast));
        assertThat(nextCount(inbox)).isEqualTo(1);
        buyer.put(like(broadcast));
        assertThat(nextCount(inbox)).isEqualTo(1);
    }

    @Test
    @DisplayName("T-112 로그인하지 않았거나 방송 중이 아니면 누를 수 없고, 끝난 방송의 수는 읽을 수 있다")
    void rejected() {
        Browser visitor = Browser.visit(port);
        assertThat(visitor.put(like(broadcast)).status()).isEqualTo(401);
        assertThat(visitor.delete(like(broadcast)).status()).isEqualTo(401);

        assertThat(buyer.put("/api/broadcasts/999999999/like").status()).isEqualTo(404);
        assertThat(buyer.delete("/api/broadcasts/999999999/like").status()).isEqualTo(404);
        assertThat(buyer.get("/api/broadcasts/999999999/like").status()).isEqualTo(404);

        Broadcast scheduled =
                fixtures.scheduledBroadcast(
                        fixtures.member(Role.COMPANY),
                        fixtures.member(Role.SHOWHOST),
                        Instant.now());
        assertThat(buyer.put(like(scheduled)).errorCode()).isEqualTo("INVALID_STATE");
        assertThat(buyer.delete(like(scheduled)).errorCode()).isEqualTo("INVALID_STATE");
        assertLikes(buyer, scheduled, 0, false);

        buyer.put(like(broadcast));
        end(broadcast);
        assertThat(buyer().put(like(broadcast)).errorCode()).isEqualTo("INVALID_STATE");
        assertThat(buyer.delete(like(broadcast)).errorCode()).isEqualTo("INVALID_STATE");
        assertLikes(visitor, broadcast, 1, false);
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    @DisplayName("T-112 로그인했으면 역할과 상관없이 누르고 취소한다")
    void everyRole(Role role) {
        Browser member = Browser.as(port, fixtures.member(role));

        assertThat(member.put(like(broadcast)).status()).isEqualTo(200);
        assertLikes(member, broadcast, 1, true);
        assertThat(member.delete(like(broadcast)).status()).isEqualTo(200);
        assertLikes(member, broadcast, 0, false);
    }

    @Test
    @DisplayName("T-113 여러 명이 한꺼번에 눌러도 소식은 모아서 가고, 마지막 소식의 수가 맞다")
    void crowd() throws Exception {
        int people = 30;
        List<Browser> crowd = IntStream.range(0, people).mapToObj(i -> buyer()).toList();
        var inbox = Browser.visit(port).connect().listenBroadcast(broadcast.getId());

        together(people, i -> crowd.get(i).put(like(broadcast)));

        int news = 0;
        long last = 0;
        for (JsonNode message; (message = inbox.poll(2, TimeUnit.SECONDS)) != null; news++) {
            last = count(message);
        }
        assertThat(last).isEqualTo(people);
        // 서른 명이 누르는 데 몇 초가 걸려도 사람 수만큼 가지는 않는다.
        assertThat(news).isLessThan(people / 3);
    }

    private interface Press {
        Browser.Answer by(int person);
    }

    private static void together(int times, Press press) {
        // 기본 스레드 풀은 코어 수만큼만 함께 돈다. 모두 모인 뒤에 한꺼번에 보낸다.
        CyclicBarrier everyone = new CyclicBarrier(times);
        try (ExecutorService threads = Executors.newFixedThreadPool(times)) {
            var all =
                    IntStream.range(0, times)
                            .mapToObj(i ->
                                    threads.submit(() -> {
                                        everyone.await(10, TimeUnit.SECONDS);
                                        return press.by(i);
                                    }))
                            .toList();
            assertThat(all).allSatisfy(one -> assertThat(one.get().status()).isEqualTo(200));
        }
    }

    private static void assertLikes(Browser who, Broadcast target, long count, boolean mine) {
        JsonNode likes = who.get(like(target)).data();
        assertThat(likes.path("count").asLong()).isEqualTo(count);
        assertThat(likes.path("mine").asBoolean()).isEqualTo(mine);
    }

    private static long nextCount(BlockingQueue<JsonNode> inbox) {
        return count(LiveSocket.next(inbox));
    }

    private static long count(JsonNode message) {
        assertThat(message.path("type").asText()).isEqualTo("LIKES_CHANGED");
        return message.at("/data/count").asLong();
    }

    private Browser buyer() {
        return Browser.as(port, fixtures.member(Role.BUYER));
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

    private static String like(Broadcast target) {
        return "/api/broadcasts/" + target.getId() + "/like";
    }
}
