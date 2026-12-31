package com.tcomuse.order;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/** 결제를 끝내는 시계. 토스를 1분까지 기다릴 수 있어 다른 반복 작업과 스레드를 나눈다. */
@Configuration
@EnableScheduling
class PaymentSchedulerConfig {

    @Bean
    TaskScheduler paymentScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        // PaymentClock이 하는 일 셋이 서로를 기다리지 않는다.
        scheduler.setPoolSize(3);
        scheduler.setThreadNamePrefix("payment-");
        return scheduler;
    }
}
