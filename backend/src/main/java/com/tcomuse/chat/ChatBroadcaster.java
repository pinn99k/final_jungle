package com.tcomuse.chat;

import com.tcomuse.global.realtime.RealtimeMessage;
import com.tcomuse.global.realtime.RealtimePublisher;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;

/**
 * 올라간 글을 그 방송을 보는 모두에게 보낸다. 조용한 방송의 글은 바로, 글이 이어지는 방송의 글은 묶어서 보낸다(결정 #212).
 *
 * <p>글마다 보내면 1,000명이 보는 방송에 1초에 글 100개만 와도 10만 번을 보낸다. 서버의 계산은 대부분 이 '한 명씩 보내기'에 쓰인다. 글은 이미 저장했으므로,
 * 보내기 전에 서버가 꺼져도 화면이 다시 이어질 때 읽는다.
 */
@Component
class ChatBroadcaster {

    private static final Logger log = LoggerFactory.getLogger(ChatBroadcaster.class);
    // 1,000명이 볼 때 글이 목표의 두 배(1초에 200개)로 몰려도 버티는 간격 가운데 짧은 쪽이다. 0.1초로 줄이면 그때 서버의 CPU를 다 쓴다.
    private static final Duration INTERVAL = Duration.ofMillis(200);

    private final RealtimePublisher publisher;
    private final TaskScheduler clock;

    /** 다음 보내기가 예약된 방송과 그때 보낼 글. 여기 없는 방송은 조용하다. 있으면 예약도 꼭 하나 있다. */
    private final Map<Long, List<ChatResponse>> waiting = new HashMap<>();

    ChatBroadcaster(RealtimePublisher publisher, @Qualifier("chatScheduler") TaskScheduler clock) {
        this.publisher = publisher;
        this.clock = clock;
    }

    record Chats(List<ChatResponse> chats) {}

    /** 저장이 커밋된 뒤에 부른다. */
    synchronized void add(long broadcastId, ChatResponse chat) {
        List<ChatResponse> chats = waiting.get(broadcastId);
        if (chats == null) {
            clock.schedule(() -> sendWaiting(broadcastId), Instant.now());
            chats = new ArrayList<>();
            waiting.put(broadcastId, chats);
        }
        chats.add(chat);
    }

    private void sendWaiting(long broadcastId) {
        List<ChatResponse> chats = take(broadcastId);
        if (chats.isEmpty()) {
            return;
        }
        // 먼저 예약한다. 보내다 실패해도 그 뒤의 글은 간다.
        clock.schedule(() -> sendWaiting(broadcastId), Instant.now().plus(INTERVAL));
        try {
            publisher.toBroadcast(
                    new RealtimeMessage("CHAT_MESSAGES", broadcastId, new Chats(chats)));
        } catch (RuntimeException e) {
            log.error("채팅을 보내지 못함: broadcastId={}", broadcastId, e);
        }
    }

    /** 모인 글을 가져간다. 지난번에 보낸 뒤로 온 글이 없으면 조용한 방송으로 돌린다. */
    private synchronized List<ChatResponse> take(long broadcastId) {
        List<ChatResponse> chats = waiting.remove(broadcastId);
        if (!chats.isEmpty()) {
            waiting.put(broadcastId, new ArrayList<>());
        }
        return chats;
    }
}
