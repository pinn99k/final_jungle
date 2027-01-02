package com.tcomuse.broadcast;

import java.time.Instant;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 시험 방송의 시계. 켠 사람이 화면을 닫고 가도 돈이 계속 나가지 않게 서버가 끝낸다. */
@Component
@ConditionalOnProperty("app.ai-broadcast.trial")
class AiTrialKeeper {

    private final AiTrialService trials;

    AiTrialKeeper(AiTrialService trials) {
        this.trials = trials;
    }

    @Scheduled(fixedDelay = 500, scheduler = "aiHostScheduler")
    void keep() {
        trials.keep(Instant.now());
    }
}
