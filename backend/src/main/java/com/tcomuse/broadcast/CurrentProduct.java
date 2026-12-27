package com.tcomuse.broadcast;

/**
 * 마지막으로 소개한 상품. {@code endedMs}가 {@code null}이면 지금 소개하는 중이다.
 *
 * @param eventId 소개를 시작했거나 끝낸 기록의 번호. 나중에 남긴 것일수록 커서, 화면이 늦게 온 소식을 가려낸다
 * @param offsetMs 소개를 시작한 방송 시각
 * @param endedMs 다음 상품으로 넘기지 않고 설명을 끝낸 방송 시각
 */
record CurrentProduct(long productId, long eventId, long offsetMs, Long endedMs) {

    boolean ended() {
        return endedMs != null;
    }
}
