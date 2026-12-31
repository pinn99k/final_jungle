package com.tcomuse.speech;

import com.tcomuse.broadcast.BroadcastRepository;
import com.tcomuse.broadcast.SpeechWarnings;
import com.tcomuse.broadcast.TimelineCaptions;
import com.tcomuse.broadcast.WarningKind;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * 쇼호스트가 한 말을 AI 엔진에서 글자로 받아, 위험한 말이면 소리를 끄고 바로잡는 말이면 켠다. 타임라인은 별도로 동의한 방송에만 쓴다 (docs/adr.md #206,
 * #225, #373).
 */
@Service
class SpeechService {

    private static final Logger log = LoggerFactory.getLogger(SpeechService.class);

    private static final Duration TICKET_LIFE = Duration.ofDays(1);
    // AI 엔진은 길어도 20초 안에 다시 보내기를 그만둔다.
    private static final Duration LINE_LIFE = Duration.ofMinutes(10);

    // AI 엔진은 듣는 동안 5초마다 알린다. 듣던 창이 닫히면 이만큼 뒤에 안다.
    private static final Duration LISTENING_LIFE = Duration.ofSeconds(10);

    /** AI 엔진에 소리를 보낼 때 내는 표. */
    record Ticket(String ticket) {

        // 로그에 실수로 찍혀도 표가 남지 않게 한다.
        @Override
        public String toString() {
            return "Ticket[]";
        }
    }

    /** 두 줄로 나뉜 판매 말을 앞말까지 보고 가리려고 잠깐 두는 마지막 줄. {@code before}는 이 줄이 처음 왔을 때의 앞줄이다. */
    private record Tail(String ticket, UUID lineId, String before, String text) {}

    // 방송이 어떻게 끝나든 앞줄이 남지 않게 지운다. 다음 줄을 다시 보내는 동안(약 16초)에는 남아 있어야 한다.
    private static final Executor LATER = CompletableFuture.delayedExecutor(20, TimeUnit.SECONDS);

    // 방송 번호로 찾는다. 메모리에만 있어 서버를 다시 켜면 사라진다. 서버를 늘리면 Valkey로 옮긴다.
    private final Map<Long, Tail> tails = new ConcurrentHashMap<>();

    private final BroadcastRepository broadcasts;
    private final SpeechWarnings warnings;
    private final SpeechProfanity profanity;
    private final StringRedisTemplate redis;
    private final TimelineCaptions captions;
    private final SpeechSettings settings;

    SpeechService(
            BroadcastRepository broadcasts,
            SpeechWarnings warnings,
            SpeechProfanity profanity,
            StringRedisTemplate redis,
            TimelineCaptions captions,
            SpeechSettings settings) {
        this.broadcasts = broadcasts;
        this.warnings = warnings;
        this.profanity = profanity;
        this.redis = redis;
        this.captions = captions;
        this.settings = settings;
    }

    /** 방송마다 마지막에 준 표만 쓸 수 있다. 말을 듣지 않는 서버이면 비어 있다. */
    Optional<Ticket> issue(long broadcastId, long hostId) {
        broadcasts
                .findByIdAndHostId(broadcastId, hostId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."))
                .requireLive();
        // 앞의 표를 못 쓰게 되므로, 새 표로 듣기 시작할 때까지는 아무도 듣지 않는다.
        redis.delete(listeningKey(broadcastId));
        var state = settings.current();
        if (!state.active()) {
            return Optional.empty();
        }
        // UUID.randomUUID는 추측할 수 없는 난수 122비트다.
        String ticket = broadcastId + "." + UUID.randomUUID() + "." + state.revision();
        redis.opsForValue().set(ticketKey(broadcastId), ticket, TICKET_LIFE);
        return Optional.of(new Ticket(ticket));
    }

    /** 이 표로 말하는 방송의 번호. 표가 다르거나 방송이 끝났으면 거절한다. */
    long check(String ticket) {
        long broadcastId = broadcastIdOf(ticket);
        if (!ticket.equals(redis.opsForValue().get(ticketKey(broadcastId)))) {
            throw refused();
        }
        var state = settings.current();
        // 두 확인 사이에 껐다 켠 경우에도 이전 연결에서 늦게 도착한 말을 받지 않는다.
        if (!state.active() || !ticket.endsWith("." + state.revision())) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "음성 감지 설정이 바뀌었습니다.");
        }
        broadcasts.findById(broadcastId).orElseThrow(SpeechService::refused).requireLive();
        return broadcastId;
    }

    /** 이 표로 지금 듣고 있다. 표가 옛것이면 거절하므로 앞의 창은 듣는 것으로 치지 않는다. */
    long stillListening(String ticket) {
        long broadcastId = check(ticket);
        redis.opsForValue()
                .set(
                        listeningKey(broadcastId),
                        ticket.substring(ticket.lastIndexOf('.') + 1),
                        LISTENING_LIFE);
        return broadcastId;
    }

    /** 어느 창에서든 이 방송의 말을 듣고 있는가. 듣지 않는 창은 이것으로만 안다. */
    record Listening(boolean listening, boolean speechToText, long revision) {}

    Listening listening(long broadcastId, long hostId) {
        broadcasts
                .findByIdAndHostId(broadcastId, hostId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."));
        var state = settings.current();
        boolean hears =
                state.active()
                        && Long.toString(state.revision())
                                .equals(redis.opsForValue().get(listeningKey(broadcastId)));
        return new Listening(hears, state.active(), state.revision());
    }

    /** 답을 못 받은 줄은 AI 엔진이 다시 보낸다. 받았다고 먼저 표시하면 소리를 끄다 실패한 말을 버리게 되므로 마지막에 표시한다. */
    void hear(String ticket, UUID lineId, Instant spokenAt, String text) {
        long broadcastId = check(ticket);
        String heard = "speech:line:" + lineId;
        // 처리한 줄을 다시 보면, 그사이 쇼호스트가 푼 말이 또 걸린다.
        if (Boolean.TRUE.equals(redis.hasKey(heard))) {
            return;
        }
        String before = before(broadcastId, ticket, lineId);
        List<String> words = profanity.find(before, text);
        if (words.isEmpty()) {
            if (profanity.apologizes(text)) {
                warnings.corrected(broadcastId, WarningKind.PROFANITY);
            }
        } else if (!profanity.apologizesAfterwards(text)) {
            warnings.caught(broadcastId, WarningKind.PROFANITY, words, spokenAt);
        }
        Tail tail = new Tail(ticket, lineId, before, text);
        tails.put(broadcastId, tail);
        LATER.execute(() -> tails.remove(broadcastId, tail));
        redis.opsForValue().set(heard, "", LINE_LIFE);
        // 경고에 걸린 발화는 해당 구간의 분석과 자막에서 함께 제외한다.
        captions.accept(broadcastId, lineId, spokenAt, words.isEmpty() ? text : null);
        log.info("말을 글자로 받음: broadcastId={}, 1줄, {}자", broadcastId, text.length());
    }

    /** 같은 연결에서 바로 앞에 온 줄. 다시 온 같은 줄이면 처음 왔을 때의 앞줄이다. 없으면 빈 글이다. */
    private String before(long broadcastId, String ticket, UUID lineId) {
        Tail tail = tails.get(broadcastId);
        if (tail == null || !tail.ticket().equals(ticket)) {
            return "";
        }
        return tail.lineId().equals(lineId) ? tail.before() : tail.text();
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

    private static String listeningKey(long broadcastId) {
        return "speech:listening:" + broadcastId;
    }

    private static String ticketKey(long broadcastId) {
        return "speech:ticket:" + broadcastId;
    }
}
