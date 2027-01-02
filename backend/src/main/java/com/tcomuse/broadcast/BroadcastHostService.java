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
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 방송을 맡은 사람이 하는 일. 자기 방송을 보고, 켜고, 끝낸다. */
@Service
@Transactional
class BroadcastHostService {

    private static final int NOTICE_MAX_LENGTH = 100;

    // 켜져 있는 것, 시작 전, 끝난 것 순서. 그 안에서는 최근 것이 앞에 오고, 시각이 같으면 나중에 만든 것이 앞에 온다.
    private static final Comparator<Broadcast> BY_NEED =
            Comparator.comparingInt((Broadcast broadcast) -> order(broadcast.getStatus()))
                    .thenComparingLong(BroadcastHostService::distance)
                    .thenComparing(Broadcast::getId, Comparator.reverseOrder());

    record Started(BroadcastStatus status, Instant startedAt) {}

    record Ended(BroadcastStatus status, Instant endedAt, EndReason endReason) {}

    /** 소식 {@code BROADCAST_STARTED}에 담는 것. {@code docs/api.md} 6장. */
    record StartedNews(Instant startedAt, String playbackUrl) {}

    private final BroadcastRepository broadcasts;
    private final BroadcastEventStore events;
    private final RealtimePublisher publisher;
    private final BroadcastVideoStore videos;
    private final RecordingSettings recording;
    private final BroadcastEnder ender;
    private final BroadcastProductStore products;
    private final BroadcastIncidentStore incidents;
    private final AiBroadcastStore aiBroadcasts;
    private final BroadcastReviewStore reviews;
    private final TimelineChapters chapters;
    private final AiHostStage stage;

    BroadcastHostService(
            BroadcastRepository broadcasts,
            BroadcastEventStore events,
            RealtimePublisher publisher,
            BroadcastVideoStore videos,
            RecordingSettings recording,
            BroadcastEnder ender,
            BroadcastProductStore products,
            BroadcastIncidentStore incidents,
            AiBroadcastStore aiBroadcasts,
            BroadcastReviewStore reviews,
            TimelineChapters chapters,
            AiHostStage stage) {
        this.chapters = chapters;
        this.stage = stage;
        this.broadcasts = broadcasts;
        this.events = events;
        this.publisher = publisher;
        this.videos = videos;
        this.recording = recording;
        this.ender = ender;
        this.products = products;
        this.incidents = incidents;
        this.aiBroadcasts = aiBroadcasts;
        this.reviews = reviews;
    }

    @Transactional(readOnly = true)
    List<MyBroadcastResponse> mine(CurrentMember me) {
        boolean company = me.role() == Role.COMPANY;
        List<Broadcast> mine =
                company
                        ? broadcasts.findByCompanyIdAndTrialFalse(me.id())
                        : broadcasts.findByHostId(me.id());
        Map<Long, String> notes = incidents.findNotesFor(me.id());
        Map<Long, AiBroadcast> ai = company ? aiBroadcasts.findAll(me.id()) : Map.of();
        Map<Long, Integer> stars = reviews.starsOf(me.id());
        var recorded = videos.endedWithVideo(me.id());
        Instant at = now();
        return mine.stream()
                .sorted(BY_NEED)
                .map(each -> {
                    ReplayManagement replay =
                            recorded.contains(each.getId())
                                    ? each.replayManagement(at)
                                    : ReplayManagement.NONE;
                    // 맡긴 기업도 공개 영상을 볼 수 있지만 삭제는 직접 진행한 사람만 한다.
                    return MyBroadcastResponse.from(
                            each,
                            notes.get(each.getId()),
                            ai.get(each.getId()),
                            stars.get(each.getId()),
                            each.getHostId() == me.id() ? replay : ReplayManagement.NONE,
                            recording.enabled()
                                    && replay == ReplayManagement.DELETABLE
                                    && !each.replayHidden());
                })
                .toList();
    }

    Started start(long id, long hostId) {
        Broadcast broadcast = lockMine(id, hostId);
        if (broadcast.getStatus() == BroadcastStatus.SCHEDULED) {
            aiBroadcasts.find(id).ifPresent(this::requireDue);
        }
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

    /** AI 방송은 저절로 켜질 때와 같은 조건에서만 켠다. 주소로 직접 켜도 말 없는 방송이나 한참 늦은 방송이 나가지 않는다. */
    private void requireDue(AiBroadcast ai) {
        Instant now = now();
        if (ai.approvedAt() == null) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "대본을 승인해야 켤 수 있습니다.");
        }
        if (ai.startsAt().isAfter(now)) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "AI 방송은 정한 시각이 되면 저절로 켜집니다.");
        }
        if (ai.startsAt().isBefore(now.minus(AiBroadcastStarter.LATEST))) {
            throw new BusinessException(
                    ErrorCode.INVALID_STATE, "정한 시각이 한참 지나 켤 수 없습니다. 시작 시각을 다시 골라 주세요.");
        }
        if (!stage.isReady(ai.broadcastId())) {
            throw new BusinessException(
                    ErrorCode.INVALID_STATE, "AI 진행자가 아직 준비 중입니다. 준비되면 저절로 켜집니다.");
        }
    }

    /** 정한 시각에 저절로 켠다. 켤 방송을 찾은 뒤에 기업이 시각을 뒤로 바꿨으면 켜지 않는다. */
    void startDue(long id, long hostId) {
        lockMine(id, hostId);
        if (aiBroadcasts.find(id).filter(ai -> !ai.startsAt().isAfter(now())).isPresent()) {
            start(id, hostId);
        }
    }

    /** 소개하는 상품을 바꾼다. 이때의 방송 시각이 그 상품의 설명 장면이 시작하는 곳이다. */
    CurrentProduct introduce(long id, long hostId, long productId) {
        return introduce(id, hostId, productId, null);
    }

    CurrentProduct introduce(long id, long hostId, long productId, Long expectedEvent) {
        Broadcast broadcast = lockMine(id, hostId);
        broadcast.requireLive();
        if (!products.contains(id, productId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "이 방송에 없는 상품입니다.");
        }
        // 버튼을 두 번 눌러도 소개를 시작한 때가 뒤로 밀리지 않는다.
        Optional<CurrentProduct> current = products.findCurrent(id);
        if (current.isPresent()
                && current.get().productId() == productId
                && !current.get().ended()) {
            return current.get();
        }
        if (expectedEvent != null
                && !current.map(CurrentProduct::eventId).orElse(0L).equals(expectedEvent))
            throw new BusinessException(ErrorCode.INVALID_STATE, "소개 상품이 바뀌었어요. 다시 확인해 주세요.");
        Instant at = now();
        long eventId = events.productChanged(broadcast, productId, at);
        chapters.start(broadcast, productId, at);
        CurrentProduct next =
                new CurrentProduct(productId, eventId, broadcast.offsetMsAt(at), null);
        publisher.toBroadcast(new RealtimeMessage("PRODUCT_CHANGED", id, next));
        return next;
    }

    /** 다음 상품으로 넘기지 않고 설명을 끝낸다. 이때의 방송 시각에서 설명 장면도 끝난다. */
    CurrentProduct finish(long id, long hostId) {
        return finish(id, hostId, null);
    }

    CurrentProduct finish(long id, long hostId, Long expectedEvent) {
        Broadcast broadcast = lockMine(id, hostId);
        broadcast.requireLive();
        CurrentProduct current =
                products.findCurrent(id)
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_INTRODUCED));
        if (current.ended()) {
            return current;
        }
        // 누른 뒤 새 상품으로 넘어갔으면 화면에서 본 적 없는 소개를 끝내면 안 된다.
        if (expectedEvent != null && current.eventId() != expectedEvent)
            throw new BusinessException(ErrorCode.INVALID_STATE, "소개 상품이 바뀌었어요. 다시 확인해 주세요.");
        Instant at = now();
        long eventId = events.productCleared(broadcast, at);
        CurrentProduct finished =
                new CurrentProduct(
                        current.productId(), eventId, current.offsetMs(), broadcast.offsetMsAt(at));
        publisher.toBroadcast(new RealtimeMessage("PRODUCT_CHANGED", id, finished));
        return finished;
    }

    /** 공지를 올린다. 앞의 공지는 내려간다. */
    BroadcastNotice notice(long id, long hostId, String body) {
        // 공지는 한 줄이다. 붙여 넣은 줄바꿈은 띄어쓰기로 바꾼다.
        String text = body == null ? "" : body.replaceAll("\\p{Cntrl}", " ").strip();
        if (text.isEmpty() || text.length() > NOTICE_MAX_LENGTH) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "공지는 1자부터 100자까지 쓸 수 있습니다.");
        }
        Broadcast broadcast = lockMine(id, hostId);
        if (broadcast.post(text, now())) {
            publisher.toBroadcast(new RealtimeMessage("NOTICE_CHANGED", id, broadcast.getNotice()));
        }
        return broadcast.getNotice();
    }

    Ended end(long id, long hostId) {
        Broadcast broadcast = lockMine(id, hostId);
        ender.end(broadcast, EndReason.HOST);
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
