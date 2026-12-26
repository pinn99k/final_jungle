package com.tcomuse.broadcast;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * 시간이 다 된 방송을 끝내고, 끝난 방송의 영상을 끊고 통로를 지운다.
 *
 * <p>누가 어떤 이유로 끝냈든 여기서 한 번에 처리한다. AWS가 답하지 않거나 서버가 꺼졌다 켜져도 남은 것을 다시 지운다.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty("app.video.enabled")
class EndedVideoCleaner {

    private final BroadcastTimeLimit timeLimit;
    private final BroadcastVideoService videos;

    EndedVideoCleaner(BroadcastTimeLimit timeLimit, BroadcastVideoService videos) {
        this.timeLimit = timeLimit;
        this.videos = videos;
    }

    @Scheduled(fixedDelay = 5_000)
    void endOverdue() {
        timeLimit.endOverdue();
    }

    @Scheduled(fixedDelay = 5_000)
    void clean() {
        videos.closeEnded();
    }
}
