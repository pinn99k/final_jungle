package com.tcomuse.broadcast;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.speech.SpeechSettings;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    record Settings(
            boolean enabled,
            boolean autoSwitch,
            String stopReason,
            UUID revision,
            boolean speechAvailable,
            List<String> topics,
            boolean analyzing,
            long waiting,
            Long lastCaptionMs,
            Long lastExcludedMs,
            TimelineProgress.Analysis lastAnalysis) {}

    private static final UUID INITIAL = new UUID(0, 0);

    private record Config(boolean enabled, boolean autoSwitch, String stopReason, UUID revision) {}

    private record Queue(long waiting, Long lastCaptionMs, Long lastExcludedMs) {}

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
    private final TimelineCaptions captions;
    private final Recordings recordings;
    private final SpeechSettings speechSettings;
    private final TimelineProgress progress;
    private final TimelineChapters chapters;

    TimelineService(
            BroadcastRepository broadcasts,
            BroadcastVideoStore videos,
            BroadcastProductStore products,
            TimelineKeys keys,
            JdbcClient jdbc,
            Recordings recordings,
            TimelineCaptions captions,
            SpeechSettings speechSettings,
            TimelineProgress progress,
            TimelineChapters chapters) {
        this.chapters = chapters;
        this.broadcasts = broadcasts;
        this.videos = videos;
        this.products = products;
        this.keys = keys;
        this.jdbc = jdbc;
        this.captions = captions;
        this.speechSettings = speechSettings;
        this.progress = progress;
        this.recordings = recordings;
    }

    private Config config(long id) {
        return jdbc.sql(
                        "SELECT enabled,auto_switch,stop_reason,revision FROM timeline_settings WHERE broadcast_id=:id")
                .param("id", id)
                .query(Config.class)
                .optional()
                .orElse(new Config(false, false, null, INITIAL));
    }

    // 다시 켤 때는 저장된 중단 사유 대신 오늘의 잔액을 확인한다. 실제 예약은 분석 직전에 한다.
    private boolean withinLimit(long id) {
        return jdbc.sql(
                        """
                        SELECT NOT EXISTS (SELECT 1 FROM timeline_settings WHERE broadcast_id=:id AND spent>:broadcast)
                          AND NOT EXISTS (SELECT 1 FROM timeline_daily_cost WHERE day=:day AND spent>:daily)
                        """)
                .param("id", id)
                .param("day", LocalDate.now(ZoneId.of("Asia/Seoul")))
                .param("broadcast", TimelineJobs.BROADCAST_LIMIT - TimelineJobs.RESERVE)
                .param("daily", TimelineJobs.DAILY_LIMIT - TimelineJobs.RESERVE)
                .query(Boolean.class)
                .single();
    }

    Settings settings(long id, long hostId) {
        Broadcast b =
                broadcasts
                        .findByIdAndHostId(id, hostId)
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (b.getStatus() == BroadcastStatus.ENDED)
            throw new BusinessException(ErrorCode.INVALID_STATE);
        var saved = config(id);
        var assessment = progress.read(id);
        var available = captions.available() && keys.active().isPresent();
        boolean enabled = saved.enabled();
        String reason = saved.stopReason();
        if (!available) reason = "UNAVAILABLE";
        else if (!enabled && !withinLimit(id)) reason = "LIMIT";
        else if ("LIMIT".equals(reason)) reason = null;
        var queue =
                available && enabled
                        ? jdbc.sql(
                                        """
                                        SELECT count(*) FILTER (WHERE NOT processed) AS waiting,
                                          max(offset_ms) FILTER (WHERE masked_text<>'') AS last_caption_ms,
                                          max(offset_ms) FILTER (WHERE masked_text='') AS last_excluded_ms
                                        FROM timeline_lines WHERE broadcast_id=:id AND revision=:rev AND expires_at>now()
                                        """)
                                .param("id", id)
                                .param("rev", saved.revision())
                                .query(Queue.class)
                                .single()
                        : new Queue(0, null, null);
        return new Settings(
                enabled,
                false,
                reason,
                saved.revision(),
                speechSettings.current().active(),
                TimelineJobs.TOPICS,
                available && enabled && progress.analyzing(id, saved.revision()),
                queue.waiting(),
                queue.lastCaptionMs(),
                queue.lastExcludedMs(),
                assessment == null ? null : assessment.last());
    }

    @Transactional
    void configure(long id, long hostId, boolean enabled, boolean automatic) {
        configure(id, hostId, enabled, automatic, null);
    }

    @Transactional
    void configure(long id, long hostId, boolean enabled, boolean automatic, UUID expected) {
        Broadcast b =
                broadcasts
                        .findWithLockByIdAndHostId(id, hostId)
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (b.getStatus() == BroadcastStatus.ENDED)
            throw new BusinessException(ErrorCode.INVALID_STATE);
        // 예전 화면이 자동 전환을 함께 요청해도 상품 전환 권한을 AI에 주지 않는다.
        if (automatic && !enabled) throw new BusinessException(ErrorCode.VALIDATION_ERROR);
        if (enabled
                && (!captions.available()
                        || !speechSettings.current().active()
                        || !jdbc.sql("SELECT active FROM timeline_keys WHERE active FOR SHARE")
                                .query(Boolean.class)
                                .optional()
                                .orElse(false)))
            throw new BusinessException(ErrorCode.INVALID_STATE, "음성 인식과 AI 연결 설정을 확인해 주세요.");
        var saved = config(id);
        if (expected != null && !saved.revision().equals(expected))
            throw new BusinessException(
                    ErrorCode.INVALID_STATE, "다른 창에서 타임라인 설정을 바꿨어요. 다시 확인해 주세요.");
        if (saved.enabled() == enabled && !saved.autoSwitch() && saved.stopReason() == null) return;
        if (enabled && !withinLimit(id))
            throw new BusinessException(ErrorCode.INVALID_STATE, "방송별 또는 일일 분석 한도에 도달했어요.");
        // 끌 때 남은 자막을 폐기해 다시 켠 뒤에 섞이지 않게 한다.
        jdbc.sql(
                        "UPDATE timeline_lines SET processed=true WHERE broadcast_id=:id AND NOT processed")
                .param("id", id)
                .update();
        Instant at = Instant.now();
        jdbc.sql(
                        """
                        INSERT INTO timeline_settings(broadcast_id,enabled,auto_switch,revision,changed_at)
                        VALUES(:id,:enabled,false,:revision,:at)
                        ON CONFLICT (broadcast_id) DO UPDATE SET enabled=excluded.enabled,auto_switch=excluded.auto_switch,
                            revision=excluded.revision,changed_at=excluded.changed_at,stop_reason=NULL
                        """)
                .param("id", id)
                .param("enabled", enabled)
                .param("at", java.sql.Timestamp.from(at))
                .param("revision", UUID.randomUUID())
                .update();
        if (enabled && b.getStatus() == BroadcastStatus.LIVE) {
            products.findCurrent(id)
                    .filter(p -> !p.ended())
                    .ifPresent(p -> chapters.start(b, p.productId(), at));
        }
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
        if (b.getStatus() == BroadcastStatus.LIVE) {
            List<Mark> marks = publicMarks(id);
            return new Timeline(marks.isEmpty() ? "PREPARING" : "READY", marks, null);
        }

        ScenePlaylist playlist = recording(b, channel.get());
        if (!stillVisible(b, admin)) return Timeline.none();
        long durationMs = playlist.length().toMillis();
        if (durationMs == 0)
            return playlist.reachedEnd()
                    ? Timeline.none()
                    : new Timeline("PREPARING", List.of(), null);
        // 녹화를 읽는 사이 만료되거나 제외된 목차는 응답에서 뺀다.
        var marks =
                publicMarks(id).stream()
                        .filter(mark ->
                                playlist.contains(b.getStartedAt().plusMillis(mark.offsetMs())))
                        .toList();
        return new Timeline(
                "READY",
                marks,
                new Replay(
                        "/api/broadcasts/%d/scenes/full/playlist.m3u8".formatted(id), durationMs));
    }

    private List<Mark> publicMarks(long id) {
        return jdbc.sql(
                        """
                        SELECT product_id,topic,offset_ms FROM timeline_marks
                        WHERE broadcast_id=:id AND expires_at>now() ORDER BY offset_ms
                        """)
                .param("id", id)
                .query(Mark.class)
                .list();
    }

    record ReplayPoint(String url, long positionMs) {}

    ReplayPoint replayPoint(long id, long atMs, boolean admin) {
        long positionMs = fullReplay(id, atMs, admin).positionMs();
        String url =
                "/api/broadcasts/%d/scenes/full/playlist.m3u8?atMs=%d&positionMs=%d"
                        .formatted(id, atMs, positionMs);
        return new ReplayPoint(url, positionMs);
    }

    String fullPlaylist(long id, Long atMs, Long positionMs, boolean admin) {
        if ((atMs == null) != (positionMs == null))
            throw new BusinessException(ErrorCode.VALIDATION_ERROR);
        var replay = fullReplay(id, atMs, admin);
        // 위치 조회 뒤 늦게 도착한 조각이 앞에 끼어도 다른 장면을 재생하지 않는다.
        if (positionMs != null && positionMs != replay.positionMs())
            throw new BusinessException(ErrorCode.SCENE_NOT_READY);
        return replay.playlist().text();
    }

    private record FullReplay(ScenePlaylist playlist, long positionMs) {}

    private FullReplay fullReplay(long id, Long atMs, boolean admin) {
        Broadcast b =
                broadcasts
                        .findById(id)
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (b.getStatus() != BroadcastStatus.ENDED || !b.canReadReplay(Instant.now(), admin))
            throw new BusinessException(ErrorCode.INVALID_STATE);
        if (atMs != null && (atMs < 0 || atMs >= b.offsetMsAt(b.getEndedAt())))
            throw new BusinessException(ErrorCode.VALIDATION_ERROR);
        String channel =
                videos.recordingChannel(id)
                        .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_STATE));
        ScenePlaylist playlist = recording(b, channel);
        if (!stillVisible(b, admin)) throw new BusinessException(ErrorCode.INVALID_STATE);
        if (playlist.length().toMillis() == 0)
            throw new BusinessException(
                    playlist.reachedEnd() ? ErrorCode.INVALID_STATE : ErrorCode.SCENE_NOT_READY);
        if (atMs == null) return new FullReplay(playlist, 0);
        Instant at = b.getStartedAt().plusMillis(atMs);
        long positionMs =
                playlist.positionMs(at)
                        .orElseThrow(() ->
                                new BusinessException(
                                        playlist.pendingAt(at)
                                                ? ErrorCode.SCENE_NOT_READY
                                                : ErrorCode.NOT_FOUND));
        return new FullReplay(playlist, positionMs);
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
