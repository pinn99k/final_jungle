package com.tcomuse.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.support.IntegrationTest;
import io.lettuce.core.cluster.SlotHash;
import java.net.ServerSocket;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

/** 때를 손으로 넣어, 언제부터 막고 언제 풀리는지 진짜 Redis로 본다. */
@IntegrationTest
class FloodGuardTest {

    private static final Instant START = Instant.parse("2026-12-27T12:00:00Z");
    // 시험끼리 Redis를 함께 쓴다. 저마다 다른 사람으로 쓴다.
    private static final AtomicLong MEMBERS = new AtomicLong(1_000_000_000);

    private final long jimin = MEMBERS.incrementAndGet();
    private final long other = MEMBERS.incrementAndGet();

    @Autowired private StringRedisTemplate redis;
    @Autowired private FloodGuard guard;

    @Test
    @DisplayName("T-162 같은 말은 30초에 두 번까지 쓰고, 세 번째부터 10초 동안 쉰다")
    void repeated() {
        assertThat(says(jimin, "저요!", 0)).isNull();
        assertThat(says(jimin, " 저요! ", 2)).isNull();
        assertThat(says(jimin, "저요!", 4)).isEqualTo("CHAT_REPEATED 10");

        // 쉬는 동안에는 다른 말도 못 쓴다. 자꾸 눌러도 쉬는 시간은 늘지 않는다.
        assertThat(says(jimin, "세탁기 돌려도 돼요?", 6)).isEqualTo("CHAT_REPEATED 8");
        assertThat(says(jimin, "세탁기 돌려도 돼요?", 13.5)).isEqualTo("CHAT_REPEATED 1");
        assertThat(says(jimin, "세탁기 돌려도 돼요?", 14)).isNull();

        // 풀린 뒤에도 30초 안에 쓴 두 번은 그대로 센다.
        assertThat(says(jimin, "저요!", 15)).isEqualTo("CHAT_REPEATED 10");
        assertThat(says(jimin, "저요!", 30)).isNull();
    }

    @Test
    @DisplayName("T-162 3초에 5개까지 쓰고, 여섯 번째부터 10초 동안 쉰다")
    void tooFast() {
        for (int i = 0; i < 5; i++) {
            assertThat(says(jimin, "글 " + i, i * 0.2)).isNull();
        }
        assertThat(says(jimin, "글 5", 2.9)).isEqualTo("CHAT_TOO_FAST 10");
        assertThat(says(jimin, "글 6", 12.9)).isNull();
    }

    @Test
    @DisplayName("T-162 1초에 하나쯤 다른 말을 쓰는 사람은 막지 않는다")
    void steady() {
        // 사람이 쓰는 간격은 고르지 않다. 0.8초와 1.2초를 번갈아 둔다.
        for (int i = 0; i < 60; i++) {
            assertThat(says(jimin, "글 " + i, i + i % 2 * 0.2)).isNull();
        }
        // 쉬지 않고 오래 써도 30초가 지난 글은 기억에 쌓이지 않는다.
        assertThat(redis.opsForList().size(FloodGuard.key(jimin, "said"))).isLessThanOrEqualTo(31);
    }

    @Test
    @DisplayName("T-162 한 사람이 쉬어도 다른 사람은 쓴다")
    void onlyTheFlooder() {
        for (int i = 0; i < 3; i++) {
            says(jimin, "사세요", i);
        }
        assertThat(says(other, "사세요", 3)).isNull();
        assertThat(says(jimin, "사세요", 3)).isNotNull();
    }

    @Test
    @DisplayName("T-162 답을 못 받아 다시 보낸 글은 되풀이한 말로 세지 않는다")
    void resendIsNotRepeated() {
        UUID first = UUID.randomUUID();
        for (int i = 0; i < 4; i++) {
            assertThat(says(jimin, first, "저요!", i * 3)).isNull();
        }
        UUID second = UUID.randomUUID();
        assertThat(says(jimin, second, "저요!", 12)).isNull();
        assertThat(says(jimin, second, "저요!", 13)).isNull();
        assertThat(says(jimin, "저요!", 14)).isEqualTo("CHAT_REPEATED 10");
    }

    @Test
    @DisplayName("T-162 자바의 hashCode가 같은 다른 말은 되풀이한 말이 아니다")
    void sameHashCodeIsNotRepeated() {
        assertThat("Aa".hashCode()).isEqualTo("BB".hashCode());
        assertThat(says(jimin, "Aa", 0)).isNull();
        assertThat(says(jimin, "Aa", 4)).isNull();
        assertThat(says(jimin, "BB", 8)).isNull();
        assertThat(says(jimin, "Aa", 12)).isEqualTo("CHAT_REPEATED 10");
    }

    @Test
    @DisplayName("T-162 너무 빨리 쓰면서 같은 말도 세 번째면 되풀이했다고 알린다")
    void repeatedComesFirst() {
        for (String body : List.of("하나", "둘", "셋", "사세요", "사세요")) {
            assertThat(says(jimin, body, 0)).isNull();
        }
        // 10초 뒤에도 이 말은 못 쓴다. "너무 빨랐다"고 하면 화면이 "다시 쓸 수 있다"고 틀리게 말한다.
        assertThat(says(jimin, "사세요", 1)).isEqualTo("CHAT_REPEATED 10");
    }

    @Test
    @DisplayName("T-162 다른 글에 쓴 번호를 붙여도 되풀이한 말로 센다")
    void reusedNumberIsRepeated() {
        UUID used = UUID.randomUUID();
        assertThat(says(jimin, used, "길어서 거절당한 글", 0)).isNull();
        assertThat(says(jimin, used, "사세요", 2)).isNull();
        assertThat(says(jimin, "사세요", 4)).isNull();
        assertThat(says(jimin, "사세요", 6)).isEqualTo("CHAT_REPEATED 10");
    }

    @Test
    @DisplayName("T-162 같은 번호로 다시 보내도 너무 빠르면 쉰다")
    void resendTooFast() {
        UUID first = UUID.randomUUID();
        for (int i = 0; i < 5; i++) {
            assertThat(says(jimin, first, "저요!", 0)).isNull();
        }
        assertThat(says(jimin, first, "저요!", 0)).isEqualTo("CHAT_TOO_FAST 10");
    }

    @Test
    @DisplayName("T-164 서버 두 대에서 한꺼번에 같은 말을 써도 두 번만 올라간다")
    void twoServersAtOnce() throws Exception {
        List<FloodGuard> servers = List.of(new FloodGuard(redis), new FloodGuard(redis));
        try (var pool = Executors.newFixedThreadPool(8)) {
            for (int round = 0; round < 20; round++) {
                long member = MEMBERS.incrementAndGet();
                var work = new ArrayList<Callable<Boolean>>();
                for (int i = 0; i < 8; i++) {
                    FloodGuard server = servers.get(i % 2);
                    work.add(() -> server.check(member, UUID.randomUUID(), "사세요", START).isEmpty());
                }
                int written = 0;
                for (var done : pool.invokeAll(work)) {
                    written += done.get() ? 1 : 0;
                }
                assertThat(written).isEqualTo(2);
            }
        }
    }

    @Test
    @DisplayName("T-164 Redis가 클러스터 모드여도 한 사람의 기억은 같은 칸에 놓인다")
    void sameSlot() {
        assertThat(SlotHash.getSlot(FloodGuard.key(jimin, "rest")))
                .isEqualTo(SlotHash.getSlot(FloodGuard.key(jimin, "said")));
    }

    @Test
    @DisplayName("T-164 기억은 저절로 지워진다")
    void forgets() {
        for (int i = 0; i < 3; i++) {
            says(jimin, "사세요", 0);
        }

        assertThat(redis.getExpire(FloodGuard.key(jimin, "said"), TimeUnit.SECONDS))
                .isBetween(25L, 30L);
        assertThat(redis.getExpire(FloodGuard.key(jimin, "rest"), TimeUnit.SECONDS))
                .isBetween(5L, 10L);
    }

    @Test
    @DisplayName("T-165 Redis가 답하지 않으면 1초쯤 기다렸다가 통과시킨다")
    void passesWhenRedisIsSilent() throws Exception {
        // 잇는 것은 받고 아무 답도 하지 않는다.
        try (var silent = new ServerSocket(0)) {
            var connections =
                    new LettuceConnectionFactory(
                            new RedisStandaloneConfiguration("localhost", silent.getLocalPort()),
                            LettuceClientConfiguration.builder()
                                    .commandTimeout(Duration.ofSeconds(1))
                                    .build());
            connections.afterPropertiesSet();
            connections.start();
            try {
                var alone = new FloodGuard(new StringRedisTemplate(connections));
                Instant start = Instant.now();
                for (int i = 0; i < 3; i++) {
                    assertThat(alone.check(jimin, UUID.randomUUID(), "사세요", START)).isEmpty();
                }
                assertThat(Duration.between(start, Instant.now()))
                        .isLessThan(Duration.ofSeconds(8));
            } finally {
                connections.destroy();
            }
        }
    }

    /** 쓸 수 있으면 null, 쉬어야 하면 "까닭 남은 초". */
    private String says(long memberId, String body, double second) {
        return says(memberId, UUID.randomUUID(), body, second);
    }

    private String says(long memberId, UUID clientId, String body, double second) {
        Instant now = at(second);
        return guard.check(memberId, clientId, body, now)
                .map(rest -> rest.reason() + " " + rest.secondsLeft(now))
                .orElse(null);
    }

    private static Instant at(double second) {
        return START.plusMillis(Math.round(second * 1_000));
    }
}
