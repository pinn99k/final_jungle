package com.tcomuse.broadcast;

import java.time.Instant;

/**
 * 운영 화면의 끝난 방송 하나.
 *
 * @param endNote 운영자가 끝낸 방송이 아니면 {@code null}이다
 */
record EndedBroadcastResponse(
        long id,
        String title,
        Instant endedAt,
        EndReason endReason,
        String endNote,
        ReplayManagement replay,
        boolean replayHidden) {}
