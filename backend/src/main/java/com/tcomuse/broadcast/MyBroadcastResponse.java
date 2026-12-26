package com.tcomuse.broadcast;

import java.time.Instant;

/** 쇼호스트와 기업의 '내 방송' 한 줄. */
record MyBroadcastResponse(
        long id, String title, BroadcastStatus status, Instant scheduledAt, Instant startedAt) {

    static MyBroadcastResponse from(Broadcast broadcast) {
        return new MyBroadcastResponse(
                broadcast.getId(),
                broadcast.getTitle(),
                broadcast.getStatus(),
                broadcast.getScheduledAt(),
                broadcast.getStartedAt());
    }
}
