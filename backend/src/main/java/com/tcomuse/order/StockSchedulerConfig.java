package com.tcomuse.order;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/** 남은 수량을 보내는 시계. 이름을 정하지 않은 반복 작업은 스레드 하나를 함께 써서, AWS를 기다리는 작업이 있으면 남은 수량도 늦는다. */
@Configuration
@EnableScheduling
class StockSchedulerConfig {

    @Bean
    TaskScheduler stockScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        // 둘이 보내면 옛 재고가 나중에 도착할 수 있다. 하나를 넘기지 않는다.
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("stock-");
        return scheduler;
    }
}
