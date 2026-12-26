package com.tcomuse.broadcast;

import java.time.Instant;

/**
 * 방송 화면에 보일 것.
 *
 * @param endsAt 저절로 끝날 때. 방송 중이 아니거나 시간 제한이 없으면 {@code null}이다
 * @param endReason 끝나지 않았으면 {@code null}이다
 * @param playbackUrl 지금 틀 영상의 주소. 방송 중이 아니거나 영상이 없으면 {@code null}이다
 */
record BroadcastResponse(
        long id,
        String title,
        BroadcastStatus status,
        Instant startedAt,
        Instant endsAt,
        EndReason endReason,
        String playbackUrl) {

    static BroadcastResponse from(Broadcast broadcast, Instant endsAt, String playbackUrl) {
        return new BroadcastResponse(
                broadcast.getId(),
                broadcast.getTitle(),
                broadcast.getStatus(),
                broadcast.getStartedAt(),
                endsAt,
                broadcast.getEndReason(),
                playbackUrl);
    }
}
