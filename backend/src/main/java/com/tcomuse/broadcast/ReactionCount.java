package com.tcomuse.broadcast;

import java.time.Duration;

/** R-1007. 진행에 넘기는 값에는 개별 행동이나 브라우저 번호를 담지 않는다. */
record ReactionCount(long productId, String type, long visitorCount) {
    static final int MIN_VISITORS = 5;
    static final Duration WINDOW = Duration.ofMinutes(3);
}
