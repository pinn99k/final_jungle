package com.tcomuse.chat;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/** 채팅을 보내는 시계. 다른 반복 작업과 스레드를 함께 쓰면 그 작업이 길어질 때 채팅이 늦는다. 하나뿐이라 한 방송의 글을 온 순서대로 보낸다. */
@Configuration
class ChatSchedulerConfig {

    @Bean
    TaskScheduler chatScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("chat-");
        return scheduler;
    }
}
