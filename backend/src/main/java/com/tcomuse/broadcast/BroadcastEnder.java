package com.tcomuse.broadcast;

import com.tcomuse.global.realtime.RealtimeMessage;
import com.tcomuse.global.realtime.RealtimePublisher;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 누가 끝내든 기록과 소식이 한 번씩만 남게 여기서만 끝낸다. 영상은 {@link EndedVideoCleaner}가 끊는다. */
@Component
class BroadcastEnder {

    /** 소식 {@code BROADCAST_ENDED}에 담는 것. {@code docs/api.md} 6장. */
    record EndedNews(Instant endedAt, EndReason endReason) {}

    private final BroadcastEventStore events;
    private final SpeechWarningStore warnings;
    private final RealtimePublisher publisher;

    BroadcastEnder(
            BroadcastEventStore events, SpeechWarningStore warnings, RealtimePublisher publisher) {
        this.events = events;
        this.warnings = warnings;
        this.publisher = publisher;
    }

    /** 부르는 쪽이 방송 줄을 잠근 트랜잭션 안에서 부른다. 이미 끝난 방송이면 아무것도 하지 않고 {@code false}를 돌려준다. */
    @Transactional(propagation = Propagation.MANDATORY)
    boolean end(Broadcast broadcast, EndReason reason) {
        // DB는 마이크로초까지만 저장한다. 처음 준 답과 다시 읽은 값이 달라지지 않게 자른다.
        if (!broadcast.end(reason, Instant.now().truncatedTo(ChronoUnit.MILLIS))) {
            return false;
        }
        events.ended(broadcast, broadcast.getEndedAt());
        warnings.release(
                broadcast.getId(),
                warnings.findOpen(broadcast.getId()).stream().map(SpeechWarnings.Open::id).toList(),
                ReleasedBy.ENDED,
                broadcast.getEndedAt());
        publisher.toBroadcast(
                new RealtimeMessage(
                        "BROADCAST_ENDED",
                        broadcast.getId(),
                        new EndedNews(broadcast.getEndedAt(), broadcast.getEndReason())));
        return true;
    }
}
