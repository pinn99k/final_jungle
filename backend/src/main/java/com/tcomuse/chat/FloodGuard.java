package com.tcomuse.chat;

import com.tcomuse.global.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;
import org.springframework.util.DigestUtils;

/**
 * 도배하는 사람을 쉬게 한다. 너무 빨리 쓰는 것, 너무 많이 쓰는 것(결정 #348), 같은 말을 되풀이하는 것(결정 #232)을 본다. 도배할 때마다 경고가 쌓이고,
 * 쌓일수록 오래 쉰다.
 *
 * <p>백엔드가 두 대여도 함께 세도록 Redis에 기억한다. 세는 일은 {@code chat/flood-guard.lua}가 한다.
 */
@Component
class FloodGuard {

    private static final Logger log = LoggerFactory.getLogger(FloodGuard.class);
    private static final RedisScript<String> SCRIPT =
            RedisScript.of(new ClassPathResource("chat/flood-guard.lua"), String.class);

    // 빠르기는 실제 방송의 채팅으로 확인한 값이 아니다. 멀쩡한 손님이 막히면 고친다.
    private static final int FAST_LIMIT = 5;
    private static final Duration FAST_WINDOW = Duration.ofSeconds(3);
    // "저요!"를 두 번 쓰는 손님은 막지 않는다. 세 번째부터 도배로 본다.
    private static final int SAME_LIMIT = 2;
    // 3초에 하나꼴로 쉬지 않고 쓰면 한 사람의 글이 화면을 채운다. 다른 말이어도 쉬게 한다.
    private static final int MANY_LIMIT = 10;
    // 같은 말과 많이 쓴 글을 세는 시간
    private static final Duration RECENT_WINDOW = Duration.ofSeconds(30);
    // 첫 경고부터 차례로 쉬는 시간. 경고가 이보다 많아지면 방송이 끝날 때까지 못 쓴다.
    private static final List<Duration> RESTS =
            List.of(
                    Duration.ofSeconds(10),
                    Duration.ofSeconds(10),
                    Duration.ofSeconds(10),
                    Duration.ofMinutes(1),
                    Duration.ofMinutes(1),
                    Duration.ofMinutes(1));
    // 이 시간 동안 도배하지 않으면 경고를 처음부터 센다. "저요!" 이벤트마다 외친 손님이 두 시간에 걸쳐 금지되지 않게 한다.
    private static final Duration KEEP_WARNINGS = Duration.ofMinutes(5);
    // 금지는 방송마다 따로라서 끝난 방송의 것은 쓰이지 않는다. 방송은 길어야 2시간이라(결정 #172) 그 안에 풀리지 않는다.
    private static final Duration KEEP_BAN = Duration.ofDays(1);

    private final StringRedisTemplate redis;

    FloodGuard(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /**
     * 쓸 수 없는 까닭.
     *
     * @param warnings 이 방송에서 이번 것까지 받은 경고. 다른 방송에서 도배해 쉬는 중이면 0일 수 있다
     * @param until 다시 쓸 수 있는 때. 비어 있으면 방송이 끝날 때까지다
     */
    record Rest(ErrorCode reason, int warnings, Optional<Instant> until) {

        Optional<Long> secondsLeft(Instant now) {
            return until.map(end -> Math.ceilDiv(Duration.between(now, end).toMillis(), 1_000L));
        }

        /** 이 방송에서 받은 경고가 없거나 이미 금지됐으면 비어 있다. */
        Optional<Warning> warning() {
            if (until.isEmpty() || warnings == 0) {
                return Optional.empty();
            }
            int limit = RESTS.lastIndexOf(RESTS.get(warnings - 1)) + 1;
            return Optional.of(
                    new Warning(
                            warnings,
                            limit,
                            limit < RESTS.size() ? RESTS.get(limit).toSeconds() : null));
        }
    }

    /**
     * 쓴 사람에게 보여 줄 경고.
     *
     * @param count 지금까지 받은 경고
     * @param limit 이 횟수를 넘으면 더 오래 쉰다
     * @param nextRestSeconds 넘은 뒤에 쉬는 시간. 비어 있으면 방송이 끝날 때까지다
     */
    record Warning(int count, int limit, Long nextRestSeconds) {}

    /** 쓸 수 있으면 비어 있다. 쉬는 동안 또 써도 쉬는 시간과 경고는 늘지 않는다. */
    Optional<Rest> check(long broadcastId, long memberId, UUID clientId, String body, Instant now) {
        // 글은 해시만 남긴다. 가리기 전의 전화번호가 Redis에 남지 않고, 긴 글을 보내도 쓰는 메모리가 같다.
        // hashCode는 "Aa"와 "BB"처럼 다른 말에도 같은 값이 나와서 쓰지 않는다.
        String text =
                DigestUtils.md5DigestAsHex(
                        body == null ? new byte[0] : body.strip().getBytes(StandardCharsets.UTF_8));
        Stream<Object> rules =
                Stream.of(
                        now.toEpochMilli(),
                        String.valueOf(clientId),
                        text,
                        FAST_LIMIT,
                        FAST_WINDOW.toMillis(),
                        SAME_LIMIT,
                        MANY_LIMIT,
                        RECENT_WINDOW.toMillis(),
                        KEEP_WARNINGS.toMillis(),
                        KEEP_BAN.toMillis());
        Stream<Object> rests = RESTS.stream().map(Duration::toMillis);
        String rest;
        try {
            rest =
                    redis.execute(
                            SCRIPT,
                            List.of(
                                    key(memberId, "rest"),
                                    key(memberId, "said"),
                                    key(memberId, "warnings:" + broadcastId)),
                            Stream.concat(rules, rests).map(String::valueOf).toArray());
        } catch (DataAccessException e) {
            // 도배 몇 줄이 보이는 것이 모두의 채팅이 막히는 것보다 낫다.
            log.warn("도배인지 세지 못해 통과시킴: {}", e.getMostSpecificCause().toString());
            return Optional.empty();
        }
        if (rest == null) {
            return Optional.empty();
        }
        String[] parts = rest.split(" ");
        return Optional.of(
                new Rest(
                        ErrorCode.valueOf(parts[0]),
                        Integer.parseInt(parts[parts.length - 1]),
                        parts.length < 3
                                ? Optional.empty()
                                : Optional.of(Instant.ofEpochMilli(Long.parseLong(parts[1])))));
    }

    /** 운영 Valkey가 클러스터 모드면 스크립트 하나가 쓰는 키는 같은 칸에 있어야 한다. 중괄호 안이 같으면 같은 칸에 놓인다. */
    static String key(long memberId, String kind) {
        return "chat:flood:{" + memberId + "}:" + kind;
    }
}
