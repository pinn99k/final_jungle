package com.tcomuse.broadcast;

import java.time.Instant;

/**
 * 방송을 맡긴 기업이 남긴 평가. 고치지 않는다(결정 #331).
 *
 * @param message 적지 않았으면 {@code null}이다
 */
record BroadcastReview(int stars, String message, Instant reviewedAt) {}
