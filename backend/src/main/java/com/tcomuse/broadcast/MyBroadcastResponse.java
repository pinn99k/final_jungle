package com.tcomuse.broadcast;

import java.time.Instant;

/** 쇼호스트와 기업의 '내 방송' 한 줄. {@code hostId}가 자기 번호이면 켜고 끌 수 있다. */
record MyBroadcastResponse(
        long id, String title, BroadcastStatus status, long hostId, Instant startedAt) {

    static MyBroadcastResponse from(Broadcast broadcast) {
        return new MyBroadcastResponse(
                broadcast.getId(),
                broadcast.getTitle(),
                broadcast.getStatus(),
                broadcast.getHostId(),
                broadcast.getStartedAt());
    }
}
