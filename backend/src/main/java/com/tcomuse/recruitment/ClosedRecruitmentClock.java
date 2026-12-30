package com.tcomuse.recruitment;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
@EnableScheduling
class ClosedRecruitmentClock {

    private final ClosedRecruitmentNotifier notifier;

    ClosedRecruitmentClock(ClosedRecruitmentNotifier notifier) {
        this.notifier = notifier;
    }

    @Scheduled(fixedDelay = 60_000)
    void announceOverdue() {
        notifier.announceOverdue();
    }
}
