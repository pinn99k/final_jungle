package com.tcomuse.chat;

import com.tcomuse.global.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;
import org.springframework.util.DigestUtils;

/**
 * 도배하는 사람을 잠깐 쉬게 한다. 너무 빨리 쓰는 것과 같은 말을 되풀이하는 것을 본다(결정 #232).
 *
 * <p>백엔드가 두 대여도 함께 세도록 Redis에 기억한다. 세는 일은 {@code chat/flood-guard.lua}가 한다.
 */
@Component
class FloodGuard {

    private static final Logger log = LoggerFactory.getLogger(FloodGuard.class);
    private static final RedisScript<String> SCRIPT =
            RedisScript.of(new ClassPathResource("chat/flood-guard.lua"), String.class);

    // 빠르기와 쉬는 시간은 실제 방송의 채팅으로 확인한 값이 아니다. 멀쩡한 손님이 막히면 고친다.
    private static final int FAST_LIMIT = 5;
    private static final Duration FAST_WINDOW = Duration.ofSeconds(3);
    private static final Duration REST = Duration.ofSeconds(10);
    // "저요!"를 두 번 쓰는 손님은 막지 않는다. 세 번째부터 도배로 본다.
    private static final int SAME_LIMIT = 2;
    private static final Duration SAME_WINDOW = Duration.ofSeconds(30);

    private final StringRedisTemplate redis;

    FloodGuard(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** 쉬어야 하는 까닭과 다시 쓸 수 있는 때. */
    record Rest(ErrorCode reason, Instant until) {

        long secondsLeft(Instant now) {
            return Math.ceilDiv(Duration.between(now, until).toMillis(), 1_000);
        }
    }

    /** 쓸 수 있으면 비어 있다. 쉬는 동안 또 써도 쉬는 시간은 늘지 않는다. */
    Optional<Rest> check(long memberId, UUID clientId, String body, Instant now) {
        // 글은 해시만 남긴다. 가리기 전의 전화번호가 Redis에 남지 않고, 긴 글을 보내도 쓰는 메모리가 같다.
        // hashCode는 "Aa"와 "BB"처럼 다른 말에도 같은 값이 나와서 쓰지 않는다.
        String text =
                DigestUtils.md5DigestAsHex(
                        body == null ? new byte[0] : body.strip().getBytes(StandardCharsets.UTF_8));
        String rest;
        try {
            rest =
                    redis.execute(
                            SCRIPT,
                            List.of(key(memberId, "rest"), key(memberId, "said")),
                            Long.toString(now.toEpochMilli()),
                            String.valueOf(clientId),
                            text,
                            Integer.toString(FAST_LIMIT),
                            Long.toString(FAST_WINDOW.toMillis()),
                            Integer.toString(SAME_LIMIT),
                            Long.toString(SAME_WINDOW.toMillis()),
                            Long.toString(REST.toMillis()));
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
                        Instant.ofEpochMilli(Long.parseLong(parts[1]))));
    }

    /** 운영 Valkey가 클러스터 모드면 스크립트 하나가 쓰는 키는 같은 칸에 있어야 한다. 중괄호 안이 같으면 같은 칸에 놓인다. */
    static String key(long memberId, String kind) {
        return "chat:flood:{" + memberId + "}:" + kind;
    }
}
