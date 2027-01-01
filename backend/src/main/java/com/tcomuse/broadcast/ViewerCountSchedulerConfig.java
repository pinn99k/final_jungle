package com.tcomuse.broadcast;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
@EnableScheduling
class ViewerCountSchedulerConfig {

    // 종료한 방송의 AWS 정리가 지연돼도 다른 방송의 인원 전송은 계속한다.
    @Bean
    ThreadPoolTaskScheduler viewerCountScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("viewer-count-");
        return scheduler;
    }
}
