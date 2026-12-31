package com.tcomuse.broadcast;

import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 승인한 AI 방송을 정한 시각에 켠다(#322). 진행자의 첫 이야기가 소리까지 준비된 방송만 켠다(#315). 손님이 말 없는 화면을 기다리지 않게 한다. */
@Component
@ConditionalOnProperty("app.ai-broadcast.auto-start")
class AiBroadcastStarter {

    /** 임시. 서버가 꺼져 있던 동안 이보다 오래 지난 방송은 켜지 않는다. 기업이 모르는 한밤중에 켜지지 않게 한다. */
    static final Duration LATEST = Duration.ofMinutes(10);

    private static final Logger log = LoggerFactory.getLogger(AiBroadcastStarter.class);

    private final AiBroadcastStore store;
    private final BroadcastHostService hosts;
    private final AiHostStage stage;

    AiBroadcastStarter(AiBroadcastStore store, BroadcastHostService hosts, AiHostStage stage) {
        this.store = store;
        this.hosts = hosts;
        this.stage = stage;
    }

    @Scheduled(fixedDelay = 1_000)
    void startDue() {
        Instant now = Instant.now();
        store.findDue(now.minus(LATEST), now).stream()
                .filter(due -> stage.isReady(due.broadcastId()))
                .forEach(this::start);
    }

    private void start(AiBroadcastStore.Due due) {
        try {
            hosts.startDue(due.broadcastId(), due.companyId());
            log.info("AI 방송을 켬: broadcastId={}", due.broadcastId());
        } catch (RuntimeException e) {
            // 하나가 실패해도 나머지는 켠다. 실패한 것은 다음 차례에 다시 한다.
            log.error("AI 방송을 켜지 못함: broadcastId={}", due.broadcastId(), e);
        }
    }
}
