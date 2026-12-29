package com.tcomuse.broadcast;

/** 경고가 풀린 까닭. 시청자에게 가는 답과 소식에는 넣지 않는다. */
enum ReleasedBy {
    /** 바로잡는 말을 했다. */
    CORRECTED,
    /** 쇼호스트가 '잘못 걸렸어요'를 눌렀다. */
    HOST,
    /** 말을 듣는 길이 끊겨 바로잡는 말을 확인하지 못했다. */
    LOST,
    /** 방송이 끝났다. */
    ENDED
}
