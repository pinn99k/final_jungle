package com.tcomuse.broadcast;

import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 쇼호스트가 심한 욕설을 한 방송을 사람을 기다리지 않고 끝낸다 (R-501, R-502). */
@Service
public class ProfanityEnder {

    private final BroadcastRepository broadcasts;
    private final BroadcastEnder ender;
    private final BroadcastIncidentStore incidents;

    ProfanityEnder(
            BroadcastRepository broadcasts,
            BroadcastEnder ender,
            BroadcastIncidentStore incidents) {
        this.broadcasts = broadcasts;
        this.ender = ender;
        this.incidents = incidents;
    }

    /**
     * 이미 끝난 방송이면 먼저 끝낸 결과를 그대로 두고 {@code false}를 돌려준다.
     *
     * <p>방송을 읽은 트랜잭션 안에서 부르지 않는다. 먼저 읽어 둔 것이 있으면 잠근 뒤에도 옛 상태가 보여 두 번 끝낼 수 있다.
     */
    @Transactional
    public boolean end(long broadcastId, String word, Instant spokenAt) {
        Broadcast broadcast = broadcasts.findWithLockById(broadcastId).orElseThrow();
        if (!ender.end(broadcast, EndReason.PROFANITY)) {
            return false;
        }
        incidents.addProfanity(broadcastId, word, spokenAt, broadcast.getEndedAt());
        return true;
    }
}
