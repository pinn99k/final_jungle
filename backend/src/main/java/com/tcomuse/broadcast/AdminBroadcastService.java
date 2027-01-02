package com.tcomuse.broadcast;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.response.PageInfo;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 운영자가 방송에 하는 일(R-505). */
@Service
@Transactional
class AdminBroadcastService {

    private static final int RECENT = 20;

    /** {@code endedNow}가 거짓이면 이미 끝난 방송이라 적은 이유를 저장하지 않았다. */
    record Ended(BroadcastStatus status, Instant endedAt, EndReason endReason, boolean endedNow) {}

    enum Visibility {
        PUBLIC,
        PRIVATE
    }

    record EndedPage(
            List<EndedBroadcastResponse> broadcasts,
            Long nextBefore,
            List<SpeechWarningRecord> warnings,
            boolean recordingEnabled,
            @JsonInclude(JsonInclude.Include.NON_NULL) PageInfo pagination) {}

    private final RecordingSettings recording;
    private final BroadcastVideoStore videos;
    private final BroadcastRepository broadcasts;
    private final BroadcastEnder ender;
    private final BroadcastIncidentStore incidents;
    private final SpeechWarningStore warnings;

    AdminBroadcastService(
            BroadcastRepository broadcasts,
            BroadcastEnder ender,
            BroadcastIncidentStore incidents,
            SpeechWarningStore warnings,
            BroadcastVideoStore videos,
            RecordingSettings recording) {
        this.recording = recording;
        this.videos = videos;
        this.broadcasts = broadcasts;
        this.ender = ender;
        this.incidents = incidents;
        this.warnings = warnings;
    }

    @Transactional(readOnly = true)
    List<EndedBroadcastResponse> recentlyEnded() {
        return incidents.findEnded(null, "", null, null, false, RECENT, null).rows().stream()
                .limit(RECENT)
                .toList();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    EndedPage ended(
            Long before,
            String term,
            EndReason reason,
            Visibility visibility,
            boolean oldest,
            Integer requested) {
        if (requested != null && before != null)
            throw new BusinessException(ErrorCode.VALIDATION_ERROR);
        var result =
                incidents.findEnded(before, term, reason, visibility, oldest, RECENT, requested);
        var rows = result.rows();
        boolean more = rows.size() > RECENT;
        var page = more ? rows.subList(0, RECENT) : rows;
        var ids = page.stream().map(EndedBroadcastResponse::id).toList();
        return new EndedPage(
                page,
                more ? ids.getLast() : null,
                warnings.findForBroadcasts(ids),
                recording.enabled(),
                result.pagination());
    }

    void changeVisibility(long id, Visibility visibility) {
        Broadcast broadcast =
                broadcasts
                        .findWithLockById(id)
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (videos.recordingChannel(id).isEmpty())
            throw new BusinessException(ErrorCode.INVALID_STATE, "영상이 없는 방송입니다.");
        broadcast.setReplayHidden(visibility == Visibility.PRIVATE, Instant.now());
    }

    @Transactional(readOnly = true)
    List<SpeechWarningRecord> speechWarnings() {
        return warnings.findRecords(RECENT);
    }

    Ended end(long id, long operatorId, String note) {
        Broadcast broadcast =
                broadcasts
                        .findWithLockById(id)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."));
        boolean endedNow = ender.end(broadcast, EndReason.OPERATOR);
        if (endedNow) {
            incidents.add(id, operatorId, note, broadcast.getEndedAt());
        }
        return new Ended(
                broadcast.getStatus(), broadcast.getEndedAt(), broadcast.getEndReason(), endedNow);
    }
}
