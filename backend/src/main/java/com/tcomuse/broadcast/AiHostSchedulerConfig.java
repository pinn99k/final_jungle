package com.tcomuse.broadcast;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/** AI 진행자의 시계. 다른 반복 작업이 오래 걸려도 진행자의 말이 늦지 않게 따로 둔다. */
@Configuration
class AiHostSchedulerConfig {

    @Bean
    TaskScheduler aiHostScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("ai-host-");
        return scheduler;
    }
}
