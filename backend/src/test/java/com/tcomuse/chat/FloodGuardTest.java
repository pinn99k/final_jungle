package com.tcomuse.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.chat.FloodGuard.Rest;
import com.tcomuse.chat.FloodGuard.Warning;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.support.IntegrationTest;
import io.lettuce.core.cluster.SlotHash;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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
import org.springframework.util.DigestUtils;

/** 때를 손으로 넣어, 언제부터 막고 언제 풀리는지 진짜 Redis로 본다. */
@IntegrationTest
class FloodGuardTest {

    private static final Instant START = Instant.parse("2026-12-27T12:00:00Z");
    // 시험끼리 Redis를 함께 쓴다. 저마다 다른 사람으로 쓴다.
    private static final AtomicLong MEMBERS = new AtomicLong(1_000_000_000);

    private final long jimin = MEMBERS.incrementAndGet();
    private final long other = MEMBERS.incrementAndGet();
    private static final long BROADCAST = 1;
    private static final long OTHER_BROADCAST = 2;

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
    @DisplayName("T-162 배포하기 전의 서버가 적은 글도 같은 말로 센다")
    void countsWhatThePreviousVersionWrote() {
        String hash = DigestUtils.md5DigestAsHex("저요!".getBytes(StandardCharsets.UTF_8));
        for (int i = 0; i < 2; i++) {
            redis.opsForList()
                    .rightPush(
                            FloodGuard.key(jimin, "said"),
                            "%d %s %s 0".formatted(at(i).toEpochMilli(), UUID.randomUUID(), hash));
        }
        assertThat(says(jimin, "저요!", 4)).isEqualTo("CHAT_REPEATED 10");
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
    @DisplayName("T-348-1 3초에 하나쯤 다른 말을 쓰는 사람은 막지 않는다")
    void steady() {
        // 사람이 쓰는 간격은 고르지 않다. 2.8초와 3.2초를 번갈아 둔다.
        for (int i = 0; i < 60; i++) {
            assertThat(says(jimin, "글 " + i, i * 3 + i % 2 * 0.2)).isNull();
        }
        // 쉬지 않고 오래 써도 30초가 지난 글은 기억에 쌓이지 않는다.
        assertThat(redis.opsForList().size(FloodGuard.key(jimin, "said"))).isEqualTo(10);
    }

    @Test
    @DisplayName("T-348-1 다른 말이어도 30초에 10개까지 쓰고, 열한 번째부터 10초 동안 쉰다")
    void tooMany() {
        for (int i = 0; i < 10; i++) {
            assertThat(says(jimin, "글 " + i, i * 2)).isNull();
        }
        assertThat(says(other, "글 10", 20)).isNull();
        assertThat(says(jimin, "글 10", 20)).isEqualTo("CHAT_TOO_FAST 10");
        assertThat(warnings(jimin, BROADCAST)).isEqualTo("1");

        // 쉬고 나면 처음부터 센다. 쉬기 전에 쓴 글이 아직 30초 안에 있어도 10개를 다시 쓴다.
        for (int i = 0; i < 10; i++) {
            assertThat(says(jimin, "쉰 뒤 " + i, 30 + i)).isNull();
        }
        assertThat(says(jimin, "쉰 뒤 10", 40)).isEqualTo("CHAT_TOO_FAST 10");
        assertThat(warnings(jimin, BROADCAST)).isEqualTo("2");
    }

    @Test
    @DisplayName("T-348-1 30초가 지난 글은 많이 쓴 글로 세지 않는다")
    void manyForgetsAfterWindow() {
        for (int i = 0; i < 10; i++) {
            assertThat(says(jimin, "글 " + i, i * 2)).isNull();
        }
        assertThat(says(jimin, "글 10", 29.9)).isEqualTo("CHAT_TOO_FAST 10");

        for (int i = 0; i < 10; i++) {
            assertThat(says(other, "글 " + i, i * 2)).isNull();
        }
        assertThat(says(other, "글 10", 30)).isNull();
    }

    @Test
    @DisplayName("T-348-1 같은 번호로 다시 보낸 글도 많이 쓴 글로 센다")
    void resendIsCounted() {
        UUID first = UUID.randomUUID();
        for (int i = 0; i < 10; i++) {
            assertThat(says(jimin, first, "저요!", i * 2)).isNull();
        }
        assertThat(says(jimin, first, "저요!", 20)).isEqualTo("CHAT_TOO_FAST 10");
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
                    work.add(() ->
                            server.check(BROADCAST, member, UUID.randomUUID(), "사세요", START)
                                    .isEmpty());
                }
                int written = 0;
                for (var done : pool.invokeAll(work)) {
                    written += done.get() ? 1 : 0;
                }
                assertThat(written).isEqualTo(2);
                // 막힌 여섯 개는 한 번의 도배다.
                assertThat(warnings(member, BROADCAST)).isEqualTo("1");
            }
        }
    }

    @Test
    @DisplayName("T-164 Redis가 클러스터 모드여도 한 사람의 기억은 같은 칸에 놓인다")
    void sameSlot() {
        assertThat(List.of("rest", "said", "warnings:" + BROADCAST))
                .extracting(kind -> SlotHash.getSlot(FloodGuard.key(jimin, kind)))
                .containsOnly(SlotHash.getSlot(FloodGuard.key(jimin, "rest")));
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
    @DisplayName("T-166 5분 동안 도배하지 않으면 경고가 지워지고, 금지는 방송이 끝날 때까지 남는다")
    void forgetsWarningsButNotBan() {
        String warnings = FloodGuard.key(jimin, "warnings:" + BROADCAST);
        for (int i = 1; i <= 6; i++) {
            // 도배할 때마다 5분을 다시 센다.
            redis.expire(warnings, Duration.ofSeconds(5));
            floods(jimin, BROADCAST, i * 100);
            assertThat(redis.getExpire(warnings, TimeUnit.SECONDS)).isBetween(290L, 300L);
        }
        floods(jimin, BROADCAST, 700);
        // 최대 방송 시간인 2시간보다는 길고, 언젠가는 지워진다.
        assertThat(redis.getExpire(warnings, TimeUnit.HOURS)).isBetween(3L, 24L);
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
                    assertThat(alone.check(BROADCAST, jimin, UUID.randomUUID(), "사세요", START))
                            .isEmpty();
                }
                assertThat(Duration.between(start, Instant.now()))
                        .isLessThan(Duration.ofSeconds(8));
            } finally {
                connections.destroy();
            }
        }
    }

    @Test
    @DisplayName("T-166 도배할 때마다 경고가 하나씩 쌓여 10초씩 세 번, 1분씩 세 번 쉬고, 일곱 번째부터 못 쓴다")
    void warningsPileUp() {
        for (int i = 1; i <= 3; i++) {
            assertThat(floods(jimin, BROADCAST, i * 100)).isEqualTo("CHAT_REPEATED 10");
            assertThat(warnings(jimin, BROADCAST)).isEqualTo("" + i);
        }
        for (int i = 4; i <= 6; i++) {
            assertThat(floods(jimin, BROADCAST, i * 100)).isEqualTo("CHAT_REPEATED 60");
            assertThat(says(jimin, "이제 돼요?", i * 100 + 59)).isEqualTo("CHAT_REPEATED 1");
            assertThat(warnings(jimin, BROADCAST)).isEqualTo("" + i);
        }
        assertThat(floods(jimin, BROADCAST, 700)).isEqualTo("CHAT_BANNED");

        // 방송이 이어지는 동안에는 시간이 지나도 풀리지 않는다. 다른 사람은 그대로 쓴다.
        assertThat(says(jimin, "이제 돼요?", 7_200)).isEqualTo("CHAT_BANNED");
        assertThat(warnings(jimin, BROADCAST)).isEqualTo("7");
        assertThat(says(other, "저요!", 7_200)).isNull();
    }

    @Test
    @DisplayName("T-166 몇 번을 넘기면 무엇이 달라지는지 경고와 함께 알린다")
    void warnsWhatComesNext() {
        Optional<Instant> until = Optional.of(START);
        assertThat(new Rest(ErrorCode.CHAT_REPEATED, 1, until).warning())
                .contains(new Warning(1, 3, 60L));
        assertThat(new Rest(ErrorCode.CHAT_REPEATED, 3, until).warning())
                .contains(new Warning(3, 3, 60L));
        assertThat(new Rest(ErrorCode.CHAT_REPEATED, 4, until).warning())
                .contains(new Warning(4, 6, null));
        assertThat(new Rest(ErrorCode.CHAT_REPEATED, 6, until).warning())
                .contains(new Warning(6, 6, null));
        assertThat(new Rest(ErrorCode.CHAT_BANNED, 7, Optional.empty()).warning()).isEmpty();
    }

    @Test
    @DisplayName("T-166 너무 빨리 써서 쉰 것도 같은 경고로 센다")
    void bothRulesShareWarnings() {
        floods(jimin, BROADCAST, 0);
        for (int i = 0; i < 6; i++) {
            says(jimin, "글 " + i, 100);
        }
        assertThat(warnings(jimin, BROADCAST)).isEqualTo("2");
    }

    @Test
    @DisplayName("T-166 쉬는 동안 자꾸 눌러도 경고는 늘지 않는다")
    void noWarningWhileResting() {
        floods(jimin, BROADCAST, 0);
        for (int i = 0; i < 20; i++) {
            says(jimin, "저요!", 1 + i * 0.4);
        }
        assertThat(warnings(jimin, BROADCAST)).isEqualTo("1");
    }

    @Test
    @DisplayName("T-166 막힌 글을 쉬고 나서 그대로 다시 누르면 경고 없이 올라가고, 새로 쓴 같은 말은 또 막힌다")
    void sameMessageAfterRest() {
        says(jimin, "저요!", 0);
        says(jimin, "저요!", 1);
        UUID blocked = UUID.randomUUID();
        assertThat(says(jimin, blocked, "저요!", 2)).isEqualTo("CHAT_REPEATED 10");
        // 막혔다는 답을 놓쳐 쉬는 동안 다시 눌러도 경고는 그대로다.
        assertThat(says(jimin, blocked, "저요!", 5)).isEqualTo("CHAT_REPEATED 7");

        assertThat(says(jimin, blocked, "저요!", 12)).isNull();
        assertThat(warnings(jimin, BROADCAST)).isEqualTo("1");

        // 번호만 같고 글을 바꾸면 다시 누른 것이 아니다.
        assertThat(says(jimin, blocked, "사세요", 13)).isNull();
        assertThat(says(jimin, "저요!", 14)).isEqualTo("CHAT_REPEATED 10");
        assertThat(warnings(jimin, BROADCAST)).isEqualTo("2");
    }

    @Test
    @DisplayName("T-166 경고와 금지는 방송마다 따로다")
    void warningsBelongToBroadcast() {
        for (int i = 1; i <= 7; i++) {
            floods(jimin, BROADCAST, i * 100);
        }
        assertThat(says(jimin, "안녕하세요", 701)).isEqualTo("CHAT_BANNED");

        assertThat(says(jimin, OTHER_BROADCAST, "안녕하세요", 701)).isNull();
        assertThat(floods(jimin, OTHER_BROADCAST, 800)).isEqualTo("CHAT_REPEATED 10");
        assertThat(warnings(jimin, OTHER_BROADCAST)).isEqualTo("1");
    }

    @Test
    @DisplayName("T-166 다른 방송에서 도배해 쉬는 중이면 그 방송의 경고 횟수를 보이지 않는다")
    void restElsewhereShowsOwnWarnings() {
        floods(jimin, BROADCAST, 0);
        floods(jimin, BROADCAST, 100);
        floods(jimin, OTHER_BROADCAST, 200);

        assertThat(warningAt(BROADCAST, 205)).contains(new Warning(2, 3, 60L));
        assertThat(warningAt(OTHER_BROADCAST, 205)).contains(new Warning(1, 3, 60L));
        assertThat(warningAt(3, 205)).isEmpty();
    }

    private Optional<Warning> warningAt(long broadcastId, double second) {
        return guard.check(broadcastId, jimin, UUID.randomUUID(), "안녕하세요", at(second))
                .orElseThrow()
                .warning();
    }

    /** 같은 말을 세 번 써서 한 번 도배한다. 마지막 글의 답을 돌려준다. */
    private String floods(long memberId, long broadcastId, double second) {
        says(memberId, broadcastId, "사세요", second);
        says(memberId, broadcastId, "사세요", second);
        return says(memberId, broadcastId, "사세요", second);
    }

    private String warnings(long memberId, long broadcastId) {
        return redis.opsForValue().get(FloodGuard.key(memberId, "warnings:" + broadcastId));
    }

    /** 쓸 수 있으면 null, 쉬어야 하면 "까닭 남은 초", 방송이 끝날 때까지 못 쓰면 "까닭". */
    private String says(long memberId, String body, double second) {
        return says(memberId, BROADCAST, body, second);
    }

    private String says(long memberId, long broadcastId, String body, double second) {
        return says(memberId, broadcastId, UUID.randomUUID(), body, second);
    }

    private String says(long memberId, UUID clientId, String body, double second) {
        return says(memberId, BROADCAST, clientId, body, second);
    }

    private String says(
            long memberId, long broadcastId, UUID clientId, String body, double second) {
        Instant now = at(second);
        return guard.check(broadcastId, memberId, clientId, body, now)
                .map(rest ->
                        rest.reason() + rest.secondsLeft(now).map(left -> " " + left).orElse(""))
                .orElse(null);
    }

    private static Instant at(double second) {
        return START.plusMillis(Math.round(second * 1_000));
    }
}
