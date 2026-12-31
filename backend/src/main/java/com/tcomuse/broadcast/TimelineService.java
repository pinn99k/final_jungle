package com.tcomuse.broadcast;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class TimelineService {
    private static final Logger log = LoggerFactory.getLogger(TimelineService.class);

    record Mark(long productId, String topic, long offsetMs) {}

    record Replay(String url, long durationMs) {}

    record Timeline(String availability, List<Mark> marks, Replay replay) {
        static Timeline none() {
            return new Timeline("NONE", List.of(), null);
        }
    }

    record Settings(boolean enabled, boolean autoSwitch, String stopReason) {}

    record Caption(long offsetMs, String maskedText) {
        @Override
        public String toString() {
            return "Caption[offsetMs=" + offsetMs + "]";
        }
    }

    private final BroadcastRepository broadcasts;
    private final BroadcastVideoStore videos;
    private final BroadcastProductStore products;
    private final TimelineKeys keys;
    private final JdbcClient jdbc;
    private final boolean configured;
    private final Recordings recordings;

    TimelineService(
            BroadcastRepository broadcasts,
            BroadcastVideoStore videos,
            BroadcastProductStore products,
            TimelineKeys keys,
            JdbcClient jdbc,
            Recordings recordings,
            TimelineAnalyzer analyzer,
            @Value("${app.timeline.enabled:false}") boolean configured,
            @Value("${app.speech.enabled}") boolean speech) {
        this.broadcasts = broadcasts;
        this.videos = videos;
        this.products = products;
        this.keys = keys;
        this.jdbc = jdbc;
        this.configured = configured && speech && analyzer.ready();
        this.recordings = recordings;
    }

    Settings settings(long id, long hostId) {
        Broadcast b =
                broadcasts
                        .findByIdAndHostId(id, hostId)
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        b.requireLive();
        if (!configured || keys.active().isEmpty())
            return new Settings(false, false, "UNAVAILABLE");
        return jdbc.sql(
                        "SELECT enabled,auto_switch,stop_reason FROM timeline_settings WHERE broadcast_id=:id")
                .param("id", id)
                .query(Settings.class)
                .optional()
                .orElse(new Settings(false, false, null));
    }

    @Transactional
    void configure(long id, long hostId, boolean enabled, boolean automatic) {
        Broadcast b =
                broadcasts
                        .findWithLockByIdAndHostId(id, hostId)
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        b.requireLive();
        if (automatic && !enabled) throw new BusinessException(ErrorCode.VALIDATION_ERROR);
        if (enabled
                && (!configured
                        || !jdbc.sql("SELECT active FROM timeline_keys WHERE active FOR SHARE")
                                .query(Boolean.class)
                                .optional()
                                .orElse(false)))
            throw new BusinessException(ErrorCode.INVALID_STATE, "AI 타임라인 연결 설정을 확인해 주세요.");
        jdbc.sql(
                        """
                        INSERT INTO timeline_settings(broadcast_id,enabled,auto_switch,revision,changed_at)
                        VALUES(:id,:enabled,:automatic,:revision,clock_timestamp())
                        ON CONFLICT (broadcast_id) DO UPDATE SET enabled=excluded.enabled,auto_switch=excluded.auto_switch,
                            revision=excluded.revision,changed_at=excluded.changed_at,stop_reason=NULL
                        """)
                .param("id", id)
                .param("enabled", enabled)
                .param("automatic", automatic)
                .param("revision", UUID.randomUUID())
                .update();
    }

    @Transactional
    void deleteReplay(long id, CurrentMember me) {
        var found =
                switch (me.role()) {
                    case ADMIN -> broadcasts.findWithLockById(id);
                    case COMPANY, SHOWHOST -> broadcasts.findWithLockByIdAndHostId(id, me.id());
                    default -> throw new BusinessException(ErrorCode.FORBIDDEN);
                };
        Broadcast broadcast = found.orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (videos.recordingChannel(id).isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "영상이 없는 방송입니다.");
        }
        broadcast.deleteReplay(Instant.now());
    }

    Timeline read(long id, boolean admin) {
        Broadcast b =
                broadcasts
                        .findById(id)
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (!b.canReadReplay(Instant.now(), admin)) return Timeline.none();
        var channel = videos.recordingChannel(id);
        if (channel.isEmpty()) return Timeline.none();
        boolean live = b.getStatus() == BroadcastStatus.LIVE;
        List<Mark> marks = new ArrayList<>();
        for (CurrentProduct p : products.introductions(id))
            marks.add(new Mark(p.productId(), "상품 소개", p.offsetMs()));
        marks.addAll(
                jdbc.sql(
                                """
                                SELECT product_id,topic,offset_ms FROM timeline_marks
                                WHERE broadcast_id=:id AND expires_at>now() ORDER BY offset_ms
                                """)
                        .param("id", id)
                        .query(Mark.class)
                        .list());
        if (live) return new Timeline(marks.isEmpty() ? "PREPARING" : "READY", marks, null);

        ScenePlaylist playlist = recording(b, channel.get());
        if (!stillVisible(b, admin)) return Timeline.none();
        long durationMs = playlist.length().toMillis();
        if (durationMs == 0)
            return playlist.reachedEnd()
                    ? Timeline.none()
                    : new Timeline("PREPARING", List.of(), null);
        marks.removeIf(mark -> !playlist.contains(b.getStartedAt().plusMillis(mark.offsetMs())));
        return new Timeline(
                "READY",
                marks,
                new Replay(
                        "/api/broadcasts/%d/scenes/full/playlist.m3u8".formatted(id), durationMs));
    }

    String fullPlaylist(long id, boolean admin) {
        Broadcast b =
                broadcasts
                        .findById(id)
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (b.getStatus() != BroadcastStatus.ENDED || !b.canReadReplay(Instant.now(), admin))
            throw new BusinessException(ErrorCode.INVALID_STATE);
        String channel =
                videos.recordingChannel(id)
                        .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_STATE));
        ScenePlaylist playlist = recording(b, channel);
        if (!stillVisible(b, admin)) throw new BusinessException(ErrorCode.INVALID_STATE);
        if (playlist.length().toMillis() == 0)
            throw new BusinessException(
                    playlist.reachedEnd() ? ErrorCode.INVALID_STATE : ErrorCode.SCENE_NOT_READY);
        return playlist.text();
    }

    private ScenePlaylist recording(Broadcast b, String channel) {
        try {
            return ScenePlaylist.forBroadcast(
                    recordings.findAll(channel), b.getStartedAt(), b.getEndedAt());
        } catch (RuntimeException failure) {
            // 예외 원문에는 녹화 주소나 서명 정보가 들어갈 수 있다.
            log.warn(
                    "다시보기 녹화 조회 실패 broadcastId={} type={}",
                    b.getId(),
                    failure.getClass().getSimpleName());
            throw new BusinessException(ErrorCode.VIDEO_UNAVAILABLE);
        }
    }

    // 조회 중 방송이 끝나면 종료 경계를 적용하지 않은 목록이다. 강제 종료와 함께 이 경우도 막는다.
    boolean stillVisible(Broadcast b, boolean admin) {
        return b.canReadReplay(Instant.now(), admin)
                && broadcasts.replayStillVisible(b.getId(), b.getStatus(), admin);
    }

    @Transactional
    List<Caption> captions(long id, long adminId, String reason) {
        if (reason == null || !List.of("REPORT", "DISPUTE", "RECOVERY").contains(reason))
            throw new BusinessException(ErrorCode.VALIDATION_ERROR);
        if (!broadcasts.existsById(id)) throw new BusinessException(ErrorCode.NOT_FOUND);
        jdbc.sql(
                        "INSERT INTO timeline_access(admin_id,broadcast_id,reason) VALUES(:admin,:id,:reason)")
                .param("admin", adminId)
                .param("id", id)
                .param("reason", reason)
                .update();
        return jdbc.sql(
                        """
                        SELECT offset_ms,masked_text FROM timeline_lines WHERE broadcast_id=:id AND masked_text<>'' AND expires_at>now() ORDER BY offset_ms
                        """)
                .param("id", id)
                .query(Caption.class)
                .list();
    }

    boolean hasMark(long id, long productId, long offset) {
        return jdbc.sql(
                        """
                        SELECT EXISTS(SELECT 1 FROM timeline_marks WHERE broadcast_id=:id AND product_id=:product
                                AND offset_ms=:at AND expires_at>now())
                        """)
                .param("id", id)
                .param("product", productId)
                .param("at", offset)
                .query(Boolean.class)
                .single();
    }
}
