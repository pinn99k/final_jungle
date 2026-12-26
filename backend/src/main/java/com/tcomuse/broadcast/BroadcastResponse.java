package com.tcomuse.broadcast;

import java.time.Instant;

/** {@code playbackUrl}은 지금 틀 영상의 주소. 방송 중이 아니거나 영상이 없으면 {@code null}이다. */
record BroadcastResponse(
        long id, String title, BroadcastStatus status, Instant startedAt, String playbackUrl) {

    static BroadcastResponse from(Broadcast broadcast, String playbackUrl) {
        return new BroadcastResponse(
                broadcast.getId(),
                broadcast.getTitle(),
                broadcast.getStatus(),
                broadcast.getStartedAt(),
                playbackUrl);
    }
}
