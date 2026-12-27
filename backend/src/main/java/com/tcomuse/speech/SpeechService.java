package com.tcomuse.speech;

import com.tcomuse.broadcast.BroadcastRepository;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/** 쇼호스트가 한 말을 AI 엔진에서 글자로 받는다. 글자는 저장하지 않는다 (docs/adr.md #0000). */
@Service
class SpeechService {

    private static final Logger log = LoggerFactory.getLogger(SpeechService.class);

    private static final Duration TICKET_LIFE = Duration.ofDays(1);
    // AI 엔진은 길어도 20초 안에 다시 보내기를 그만둔다.
    private static final Duration LINE_LIFE = Duration.ofMinutes(10);

    /** AI 엔진에 소리를 보낼 때 내는 표. */
    record Ticket(String ticket) {

        // 로그에 실수로 찍혀도 표가 남지 않게 한다.
        @Override
        public String toString() {
            return "Ticket[]";
        }
    }

    private final BroadcastRepository broadcasts;
    private final StringRedisTemplate redis;
    private final boolean enabled;

    SpeechService(
            BroadcastRepository broadcasts,
            StringRedisTemplate redis,
            @Value("${app.speech.enabled}") boolean enabled) {
        this.broadcasts = broadcasts;
        this.redis = redis;
        this.enabled = enabled;
    }

    /** 방송마다 마지막에 준 표만 쓸 수 있다. 말을 듣지 않는 서버이면 비어 있다. */
    Optional<Ticket> issue(long broadcastId, long hostId) {
        broadcasts
                .findByIdAndHostId(broadcastId, hostId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."))
                .requireLive();
        if (!enabled) {
            return Optional.empty();
        }
        // UUID.randomUUID는 추측할 수 없는 난수 122비트다.
        String ticket = broadcastId + "." + UUID.randomUUID();
        redis.opsForValue().set(ticketKey(broadcastId), ticket, TICKET_LIFE);
        return Optional.of(new Ticket(ticket));
    }

    /** 이 표로 말하는 방송의 번호. 표가 다르거나 방송이 끝났으면 거절한다. */
    long check(String ticket) {
        long broadcastId = broadcastIdOf(ticket);
        if (!ticket.equals(redis.opsForValue().get(ticketKey(broadcastId)))) {
            throw refused();
        }
        broadcasts.findById(broadcastId).orElseThrow(SpeechService::refused).requireLive();
        return broadcastId;
    }

    void hear(String ticket, UUID lineId, String text) {
        long broadcastId = check(ticket);
        // 답이 늦으면 AI 엔진이 같은 줄을 다시 보낸다.
        if (!Boolean.TRUE.equals(
                redis.opsForValue().setIfAbsent("speech:line:" + lineId, "", LINE_LIFE))) {
            return;
        }
        log.info("말을 글자로 받음: broadcastId={}, 1줄, {}자", broadcastId, text.length());
    }

    private static long broadcastIdOf(String ticket) {
        try {
            return Long.parseLong(ticket.substring(0, Math.max(0, ticket.indexOf('.'))));
        } catch (NumberFormatException e) {
            throw refused();
        }
    }

    private static BusinessException refused() {
        return new BusinessException(ErrorCode.UNAUTHORIZED, "표가 맞지 않습니다.");
    }

    private static String ticketKey(long broadcastId) {
        return "speech:ticket:" + broadcastId;
    }
}
