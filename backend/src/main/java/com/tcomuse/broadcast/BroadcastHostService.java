package com.tcomuse.broadcast;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.auth.Role;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.realtime.RealtimeMessage;
import com.tcomuse.global.realtime.RealtimePublisher;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 방송을 맡은 사람이 하는 일. 자기 방송을 보고, 켜고, 끝낸다. */
@Service
@Transactional
class BroadcastHostService {

    // 켜져 있는 것, 시작 전, 끝난 것 순서. 그 안에서는 최근 것이 앞에 온다.
    private static final Comparator<Broadcast> BY_NEED =
            Comparator.comparingInt((Broadcast broadcast) -> order(broadcast.getStatus()))
                    .thenComparingLong(BroadcastHostService::distance)
                    .thenComparing(Broadcast::getId);

    record Started(BroadcastStatus status, Instant startedAt) {}

    record Ended(BroadcastStatus status, Instant endedAt, EndReason endReason) {}

    /** 소식 {@code BROADCAST_STARTED}에 담는 것. {@code docs/api.md} 6장. */
    record StartedNews(Instant startedAt, String playbackUrl) {}

    /** 소식 {@code BROADCAST_ENDED}에 담는 것. {@code docs/api.md} 6장. */
    record EndedNews(Instant endedAt, EndReason endReason) {}

    private final BroadcastRepository broadcasts;
    private final BroadcastEventStore events;
    private final RealtimePublisher publisher;
    private final BroadcastVideoStore videos;

    BroadcastHostService(
            BroadcastRepository broadcasts,
            BroadcastEventStore events,
            RealtimePublisher publisher,
            BroadcastVideoStore videos) {
        this.broadcasts = broadcasts;
        this.events = events;
        this.publisher = publisher;
        this.videos = videos;
    }

    @Transactional(readOnly = true)
    List<MyBroadcastResponse> mine(CurrentMember me) {
        List<Broadcast> mine =
                me.role() == Role.COMPANY
                        ? broadcasts.findByCompanyId(me.id())
                        : broadcasts.findByHostId(me.id());
        return mine.stream().sorted(BY_NEED).map(MyBroadcastResponse::from).toList();
    }

    Started start(long id, long hostId) {
        Broadcast broadcast = lockMine(id, hostId);
        if (broadcast.start(now())) {
            events.started(broadcast, broadcast.getStartedAt());
            // 시작 전부터 기다리던 사람의 화면이 저절로 영상으로 바뀐다.
            publisher.toBroadcast(
                    new RealtimeMessage(
                            "BROADCAST_STARTED",
                            id,
                            new StartedNews(
                                    broadcast.getStartedAt(),
                                    videos.findPlaybackUrl(id).orElse(null))));
        }
        return new Started(broadcast.getStatus(), broadcast.getStartedAt());
    }

    Ended end(long id, long hostId) {
        Broadcast broadcast = lockMine(id, hostId);
        if (broadcast.end(EndReason.HOST, now())) {
            events.ended(broadcast, broadcast.getEndedAt());
            publisher.toBroadcast(
                    new RealtimeMessage(
                            "BROADCAST_ENDED",
                            id,
                            new EndedNews(broadcast.getEndedAt(), broadcast.getEndReason())));
        }
        return new Ended(broadcast.getStatus(), broadcast.getEndedAt(), broadcast.getEndReason());
    }

    /** 남의 방송은 없는 방송과 똑같이 답한다. */
    private Broadcast lockMine(long id, long hostId) {
        return broadcasts
                .findWithLockByIdAndHostId(id, hostId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."));
    }

    // DB는 마이크로초까지만 저장한다. 처음 준 답과 다시 읽은 값이 달라지지 않게 자른다.
    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MILLIS);
    }

    private static int order(BroadcastStatus status) {
        return switch (status) {
            case LIVE -> 0;
            case SCHEDULED -> 1;
            case ENDED -> 2;
        };
    }

    /** 시작 전은 최근에 만든 것이, 켰거나 끝난 것은 최근에 켠 것이 앞에 오게 하는 값. */
    private static long distance(Broadcast broadcast) {
        Instant at =
                broadcast.getStatus() == BroadcastStatus.SCHEDULED
                        ? broadcast.getCreatedAt()
                        : broadcast.getStartedAt();
        return -at.toEpochMilli();
    }
}
