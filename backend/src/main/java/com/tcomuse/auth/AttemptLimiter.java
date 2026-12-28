package com.tcomuse.auth;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;
import org.springframework.util.DigestUtils;

/**
 * 로그인과 가입을 몇 번 해 봤는지 센다(docs/adr.md #273). 백엔드가 두 대여도 함께 세도록 Redis에 기억한다.
 *
 * <p>Redis가 멈추면 세지 않고 통과시킨다. 로그인은 어차피 세션을 만들지 못해 실패하고, 가입은 막는 것보다 받는 것이 낫다.
 */
@Component
class AttemptLimiter {

    private static final Logger log = LoggerFactory.getLogger(AttemptLimiter.class);
    private static final RedisScript<Long> TAKE =
            RedisScript.of(new ClassPathResource("auth/attempt-limit.lua"), Long.class);
    // 그사이 시간이 지나 지워졌는데 줄이면, 지워지지 않는 -1이 남는다.
    private static final RedisScript<Long> GIVE_BACK =
            RedisScript.of(
                    "if redis.call('EXISTS', KEYS[1]) == 1 then return redis.call('DECR', KEYS[1]) end",
                    Long.class);

    private final StringRedisTemplate redis;

    AttemptLimiter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /**
     * @param window 횟수를 기억하는 시간. 다 쓰면 이 시간이 지나야 풀린다
     * @param renewed 할 때마다 시간을 처음부터 다시 잰다. 아니면 처음 한 때부터 잰다
     */
    record Rule(String name, int limit, Duration window, boolean renewed) {

        Rule {
            if (limit <= 0) {
                throw new IllegalArgumentException("횟수 제한은 1 이상이어야 합니다: " + limit);
            }
            if (window == null || window.toMillis() <= 0) {
                throw new IllegalArgumentException("기억하는 시간은 1밀리초 이상이어야 합니다: " + window);
            }
        }
    }

    /** 한 번을 쓴다. 다 썼으면 풀릴 때까지 남은 시간을 돌려준다. 막힌 동안 또 해도 시간은 늘지 않는다. */
    Optional<Duration> take(Rule rule, String who) {
        Long left =
                orNull(() ->
                        redis.execute(
                                TAKE,
                                List.of(key(rule, who)),
                                String.valueOf(rule.limit()),
                                String.valueOf(rule.window().toMillis()),
                                rule.renewed() ? "1" : "0"));
        return Optional.ofNullable(left).map(Duration::ofMillis);
    }

    /** 쓴 한 번을 되돌린다. */
    void giveBack(Rule rule, String who) {
        orNull(() -> redis.execute(GIVE_BACK, List.of(key(rule, who))));
    }

    /** 처음부터 다시 센다. */
    void forget(Rule rule, String who) {
        orNull(() -> redis.delete(key(rule, who)));
    }

    /** 사람에게 알려 줄 남은 시간. 그때 다시 했는데 또 막히지 않게 올리고, 0분 뒤로 나오지 않게 최소 1분으로 알린다. */
    static String inMinutes(Duration left) {
        return Math.max(1L, Math.ceilDiv(left.toMillis(), 60_000L)) + "분 뒤";
    }

    private static <T> T orNull(Supplier<T> command) {
        try {
            return command.get();
        } catch (DataAccessException e) {
            log.warn("횟수를 세지 못해 통과시킴: {}", e.getMostSpecificCause().toString());
            return null;
        }
    }

    // 이메일과 IP가 Redis에 그대로 남지 않고, 긴 이메일을 보내도 쓰는 메모리가 같다.
    private static String key(Rule rule, String who) {
        return "auth:attempts:"
                + rule.name()
                + ":"
                + DigestUtils.md5DigestAsHex(who.getBytes(StandardCharsets.UTF_8));
    }
}
