package com.tcomuse.broadcast;

public enum EndReason {
    HOST,
    OPERATOR,
    PROFANITY,
    /** 최대 방송 시간이 지나 서버가 끝냈다. */
    TIME_LIMIT
}
