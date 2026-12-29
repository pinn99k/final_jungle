package com.tcomuse.broadcast;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/** 모은 누름을 저장하는 시계. 이름을 정하지 않은 반복 작업은 스레드 하나를 함께 써서, AWS를 기다리는 작업이 있으면 누름이 계속 쌓인다. */
@Configuration
@EnableScheduling
class ClickSchedulerConfig {

    @Bean
    TaskScheduler clickScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("click-");
        // 서버를 끌 때 저장하던 것을 끊지 않는다.
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(10);
        return scheduler;
    }
}
