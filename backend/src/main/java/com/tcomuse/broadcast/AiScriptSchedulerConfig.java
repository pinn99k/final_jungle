package com.tcomuse.broadcast;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/** AI를 기다리는 시계. 이름을 정하지 않은 반복 작업은 스레드 하나를 함께 써서, 대본을 몇 분 기다리는 동안 방송 켜기가 멈춘다. */
@Configuration
@EnableScheduling
class AiScriptSchedulerConfig {

    @Bean
    TaskScheduler aiScriptScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(2);
        scheduler.setThreadNamePrefix("ai-script-");
        return scheduler;
    }
}
