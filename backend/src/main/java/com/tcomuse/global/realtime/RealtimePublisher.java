package com.tcomuse.global.realtime;

import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 서버가 화면으로 먼저 보내는 유일한 길.
 *
 * <p>DB에 저장이 끝난 뒤에 보낸다. 저장에 실패한 일이 화면에만 보이거나, 소식을 받은 화면이 아직 저장되지 않은 값을 읽는 일을 막는다.
 */
@Component
public class RealtimePublisher {

    private final SimpMessagingTemplate template;

    RealtimePublisher(SimpMessagingTemplate template) {
        this.template = template;
    }

    /** 그 방송을 보는 모두에게 간다. */
    public void toBroadcast(RealtimeMessage message) {
        afterCommit(
                () -> template.convertAndSend("/sub/broadcasts/" + message.broadcastId(), message));
    }

    /** 한 사람에게만 간다. 여러 창을 열었으면 모든 창이 받는다. */
    public void toMember(long memberId, RealtimeMessage message) {
        afterCommit(() ->
                template.convertAndSendToUser(Long.toString(memberId), "/queue/notices", message));
    }

    private static void afterCommit(Runnable send) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            send.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        send.run();
                    }
                });
    }
}
