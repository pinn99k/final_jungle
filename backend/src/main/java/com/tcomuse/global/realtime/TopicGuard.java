package com.tcomuse.global.realtime;

/** 아무나 들을 수 없는 방송의 소식을 가린다. */
public interface TopicGuard {

    /**
     * 구독할 때마다 부르므로 DB에 묻지 않고 답해야 한다.
     *
     * @param memberId 로그인하지 않았으면 {@code null}이다
     */
    boolean hides(long broadcastId, Long memberId);
}
