package com.tcomuse.broadcast;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
@EnableScheduling
class ViewerCountSchedulerConfig {

    // 구현체는 AsyncTaskExecutor이기도 하다. 웹소켓이 가져가지 않도록 이름으로만 선택한다.
    @Bean(defaultCandidate = false)
    TaskScheduler viewerCountScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("viewer-count-");
        return scheduler;
    }
}
