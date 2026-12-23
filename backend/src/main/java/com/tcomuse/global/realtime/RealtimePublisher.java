package com.tcomuse.global.realtime;

import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

/**
 * 서버가 화면으로 먼저 보내는 유일한 길. 채팅·딜·안내가 모두 이 클래스를 쓴다.
 *
 * <p>서버를 2대로 늘릴 때(ADR-0010 2단계) 여기만 Redis Pub/Sub으로 바꾼다.
 */
@Component
public class RealtimePublisher {

    private final SimpMessagingTemplate template;

    RealtimePublisher(SimpMessagingTemplate template) {
        this.template = template;
    }

    public void toChat(RealtimeMessage message) {
        toBroadcast("chat", message);
    }

    public void toDeal(RealtimeMessage message) {
        toBroadcast("deal", message);
    }

    /** 그 방송을 보는 모두에게 간다. 쇼호스트 경고는 {@link #toMember}로 보낸다. */
    public void toViewerAlerts(RealtimeMessage message) {
        toBroadcast("alerts", message);
    }

    /** 한 사람에게만 간다. 여러 탭을 열었으면 모든 탭이 받고, 접속하지 않았으면 아무도 받지 않는다. */
    public void toMember(long memberId, RealtimeMessage message) {
        template.convertAndSendToUser(Long.toString(memberId), "/queue/alerts", message);
    }

    private void toBroadcast(String topic, RealtimeMessage message) {
        template.convertAndSend("/sub/broadcast/" + message.broadcastId() + "/" + topic, message);
    }
}
