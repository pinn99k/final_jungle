package com.tcomuse.broadcast;

import java.time.Instant;

/**
 * 쇼호스트와 기업의 '내 방송' 한 줄. {@code hostId}가 자기 번호이면 켜고 끌 수 있다.
 *
 * @param stars 기업이 남긴 별점. 평가가 없으면 {@code null}이다
 */
record MyBroadcastResponse(
        long id,
        String title,
        BroadcastStatus status,
        long hostId,
        Instant startedAt,
        Integer stars) {

    static MyBroadcastResponse from(Broadcast broadcast, Integer stars) {
        return new MyBroadcastResponse(
                broadcast.getId(),
                broadcast.getTitle(),
                broadcast.getStatus(),
                broadcast.getHostId(),
                broadcast.getStartedAt(),
                stars);
    }
}
