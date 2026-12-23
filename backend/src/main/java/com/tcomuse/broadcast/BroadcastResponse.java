package com.tcomuse.broadcast;

import java.time.Instant;

public record BroadcastResponse(
        long id,
        String title,
        String categoryCode,
        long hostId,
        BroadcastStatus status,
        Instant startedAt,
        Instant endedAt) {

    static BroadcastResponse from(Broadcast broadcast) {
        return new BroadcastResponse(
                broadcast.getId(),
                broadcast.getTitle(),
                broadcast.getCategoryCode(),
                broadcast.getHostId(),
                broadcast.getStatus(),
                broadcast.getStartedAt(),
                broadcast.getEndedAt());
    }
}
