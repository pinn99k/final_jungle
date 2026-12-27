package com.tcomuse.like;

import com.tcomuse.global.realtime.RealtimeMessage;
import com.tcomuse.global.realtime.RealtimePublisher;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 바뀐 좋아요 수를 1초에 한 번만 모두에게 보낸다(결정 #199).
 *
 * <p>누를 때마다 보내면 보는 사람과 누르는 사람의 곱만큼 보내게 되어, 같은 길을 쓰는 채팅이 밀린다. 몇 명이 더 눌렀는지가 아니라 지금의 수를 보내므로 하나를 놓쳐도
 * 다음 소식에서 맞는다.
 */
@Component
class LikeBroadcaster {

    private static final Logger log = LoggerFactory.getLogger(LikeBroadcaster.class);

    private final LikeStore likes;
    private final RealtimePublisher publisher;

    /** 수가 바뀌었는데 아직 알리지 않은 방송. */
    private final Set<Long> changed = ConcurrentHashMap.newKeySet();

    LikeBroadcaster(LikeStore likes, RealtimePublisher publisher) {
        this.likes = likes;
        this.publisher = publisher;
    }

    record Count(long count) {}

    /** 저장이 커밋된 뒤에 부른다. */
    void changed(long broadcastId) {
        changed.add(broadcastId);
    }

    @Scheduled(fixedDelay = 1_000, scheduler = "likeScheduler")
    void sendChanged() {
        // 옮겨 적고 돈다. 실패해서 다시 넣은 방송을 같은 차례에 또 만나면, DB가 답할 때까지 쉬지 않고 돈다.
        for (long broadcastId : List.copyOf(changed)) {
            // 세기 전에 먼저 지운다. 세는 동안 누른 사람이 있으면 다시 들어와 다음 차례에 간다.
            changed.remove(broadcastId);
            try {
                Count now = new Count(likes.count(broadcastId));
                publisher.toBroadcast(new RealtimeMessage("LIKES_CHANGED", broadcastId, now));
            } catch (RuntimeException e) {
                // DB가 잠깐 답하지 않아도 마지막으로 바뀐 수는 가야 한다. 다음 차례에 다시 한다.
                changed.add(broadcastId);
                log.error("좋아요 수를 보내지 못함: broadcastId={}", broadcastId, e);
            }
        }
    }
}
