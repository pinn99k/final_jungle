package com.tcomuse.chat;

import com.tcomuse.global.error.ErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 도배하는 사람을 잠깐 쉬게 한다. 너무 빨리 쓰는 것과 같은 말을 되풀이하는 것을 본다(결정 #232).
 *
 * <p>누가 언제 썼는지는 이 서버의 메모리에만 있다. 서버를 다시 켜면 잊는다.
 */
@Component
@EnableScheduling
class FloodGuard {

    // 빠르기와 쉬는 시간은 재지 않고 넣은 임시 값이다. 실제 방송의 채팅을 보고 고친다.
    private static final int FAST_LIMIT = 5;
    private static final Duration FAST_WINDOW = Duration.ofSeconds(5);
    private static final Duration REST = Duration.ofSeconds(10);
    // "저요!"를 두 번 쓰는 손님은 막지 않는다. 세 번째부터 도배로 본다.
    private static final int SAME_LIMIT = 2;
    private static final Duration SAME_WINDOW = Duration.ofSeconds(30);

    private final Map<Long, Writer> writers = new HashMap<>();

    /** 쉬어야 하는 까닭과 다시 쓸 수 있는 때. */
    record Rest(ErrorCode reason, Instant until) {

        long secondsLeft(Instant now) {
            return Math.ceilDiv(Duration.between(now, until).toMillis(), 1_000);
        }
    }

    /** 글은 해시만 남긴다. 긴 글을 보내도 쓰는 메모리가 같다. */
    private record Said(Instant at, UUID clientId, int text, boolean again) {}

    private static final class Writer {
        private final List<Said> said = new ArrayList<>();
        private Rest rest;

        boolean resting(Instant now) {
            return rest != null && now.isBefore(rest.until());
        }

        /** 규칙이 보는 가장 긴 시간보다 오래된 것은 버린다. */
        void forgetBefore(Instant now) {
            said.removeIf(each -> !each.at().isAfter(now.minus(SAME_WINDOW)));
        }

        long count(Predicate<Said> condition) {
            return said.stream().filter(condition).count();
        }
    }

    /** 쓸 수 있으면 비어 있다. 쉬는 동안 또 써도 쉬는 시간은 늘지 않는다. */
    synchronized Optional<Rest> check(long memberId, UUID clientId, String body, Instant now) {
        Writer writer = writers.computeIfAbsent(memberId, id -> new Writer());
        if (writer.resting(now)) {
            return Optional.of(writer.rest);
        }
        writer.forgetBefore(now);

        int text = body == null ? 0 : body.strip().hashCode();
        // 답을 못 받아 다시 보낸 글은 되풀이한 말이 아니다. 빠르기에는 넣는다.
        boolean again = writer.count(said -> Objects.equals(said.clientId(), clientId)) > 0;
        ErrorCode reason = null;
        if (writer.count(said -> said.at().isAfter(now.minus(FAST_WINDOW))) >= FAST_LIMIT) {
            reason = ErrorCode.CHAT_TOO_FAST;
        } else if (!again
                && writer.count(said -> !said.again() && said.text() == text) >= SAME_LIMIT) {
            reason = ErrorCode.CHAT_REPEATED;
        }
        if (reason != null) {
            writer.rest = new Rest(reason, now.plus(REST));
            return Optional.of(writer.rest);
        }
        writer.said.add(new Said(now, clientId, text, again));
        return Optional.empty();
    }

    @Scheduled(fixedDelay = 60_000, scheduler = "chatScheduler")
    void forgetQuiet() {
        forgetQuiet(Instant.now());
    }

    /** 한동안 쓰지 않은 사람을 잊는다. 지우지 않으면 한 번이라도 쓴 사람이 모두 메모리에 남는다. */
    synchronized void forgetQuiet(Instant now) {
        writers.values()
                .removeIf(writer -> {
                    writer.forgetBefore(now);
                    return writer.said.isEmpty() && !writer.resting(now);
                });
    }

    synchronized int remembered() {
        return writers.size();
    }
}
