package com.tcomuse.like;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/** 좋아요 수를 보내는 시계. 이름을 정하지 않은 반복 작업은 스레드 하나를 함께 써서, AWS를 기다리는 작업이 있으면 좋아요도 멈춘다. */
@Configuration
@EnableScheduling
class LikeSchedulerConfig {

    @Bean
    TaskScheduler likeScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("like-");
        return scheduler;
    }
}
