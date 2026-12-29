package com.tcomuse.broadcast;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 운영자가 방송에 하는 일(R-505). */
@Service
@Transactional
class AdminBroadcastService {

    private static final int RECENT = 20;

    /** {@code endedNow}가 거짓이면 이미 끝난 방송이라 적은 이유를 저장하지 않았다. */
    record Ended(BroadcastStatus status, Instant endedAt, EndReason endReason, boolean endedNow) {}

    private final BroadcastRepository broadcasts;
    private final BroadcastEnder ender;
    private final BroadcastIncidentStore incidents;
    private final SpeechWarningStore warnings;

    AdminBroadcastService(
            BroadcastRepository broadcasts,
            BroadcastEnder ender,
            BroadcastIncidentStore incidents,
            SpeechWarningStore warnings) {
        this.broadcasts = broadcasts;
        this.ender = ender;
        this.incidents = incidents;
        this.warnings = warnings;
    }

    @Transactional(readOnly = true)
    List<EndedBroadcastResponse> recentlyEnded() {
        return incidents.findRecentlyEnded(RECENT);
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
