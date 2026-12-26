package com.tcomuse.broadcast;

import java.time.Instant;

record BroadcastResponse(long id, String title, BroadcastStatus status, Instant startedAt) {

    static BroadcastResponse from(Broadcast broadcast) {
        return new BroadcastResponse(
                broadcast.getId(),
                broadcast.getTitle(),
                broadcast.getStatus(),
                broadcast.getStartedAt());
    }
}
