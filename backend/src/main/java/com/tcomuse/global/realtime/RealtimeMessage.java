package com.tcomuse.global.realtime;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** 연동 계약 v0 4.2의 공통 봉투. */
public record RealtimeMessage(String type, long broadcastId, Instant timestamp, Object data) {

    public static RealtimeMessage of(String type, long broadcastId, Object data) {
        return new RealtimeMessage(
                type, broadcastId, Instant.now().truncatedTo(ChronoUnit.MILLIS), data);
    }
}
