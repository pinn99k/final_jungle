package com.tcomuse.broadcast;

import java.time.Instant;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.timeline.enabled", havingValue = "true")
class TimelineWorker {
    private static final Logger log = LoggerFactory.getLogger(TimelineWorker.class);
    private final TimelineJobs jobs;
    private final TimelineAnalyzer analyzer;
    private final TaskScheduler scheduler;
    private final Set<Long> running = ConcurrentHashMap.newKeySet();

    TimelineWorker(
            TimelineJobs jobs,
            TimelineAnalyzer analyzer,
            @Qualifier("timelineScheduler") TaskScheduler scheduler) {
        this.jobs = jobs;
        this.analyzer = analyzer;
        this.scheduler = scheduler;
    }

    @Scheduled(fixedDelay = 1000, scheduler = "timelineScheduler")
    void process() {
        // 한 방송의 응답을 기다리느라 다른 방송의 분석이 멈추지 않게 한다.
        for (long id : jobs.pending()) {
            if (!running.add(id)) continue;
            try {
                scheduler.schedule(
                        () -> {
                            try {
                                analyze(id);
                            } finally {
                                running.remove(id);
                            }
                        },
                        Instant.now());
            } catch (RuntimeException failure) {
                running.remove(id);
                log.warn("타임라인 작업을 예약하지 못함: broadcastId={}", id);
            }
        }
    }

    void analyze(long id) {
        TimelineJobs.Job job = jobs.reserve(id);
        if (job == null) return;
        try {
            jobs.finish(job, analyzer.analyze(job.input()));
        } catch (Exception failure) {
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            // 응답이 없어도 유료 호출이 처리됐을 수 있다. 예약 금액은 되돌리지 않는다.
            jobs.failed(job);
            log.warn("타임라인 분석 요청 실패: broadcastId={}", id);
        }
    }
}
