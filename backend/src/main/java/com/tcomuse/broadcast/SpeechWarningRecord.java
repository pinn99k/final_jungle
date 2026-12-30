package com.tcomuse.broadcast;

import java.time.Instant;

/** 운영 화면에 보일, 걸린 말 하나. 아직 풀리지 않았으면 {@code releasedAt}과 {@code releasedBy}가 {@code null}이다. */
record SpeechWarningRecord(
        long broadcastId,
        WarningKind kind,
        String word,
        Instant spokenAt,
        Instant releasedAt,
        ReleasedBy releasedBy) {}
