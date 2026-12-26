package com.tcomuse.broadcast;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 켜 둔 것을 잊은 방송에 영상 요금이 계속 나오지 않게 최대 방송 시간을 둔다(docs/adr.md #172).
 *
 * <p>영상을 보내지 않는 서버에서는 요금이 없으므로 제한하지 않는다. 그래서 내 컴퓨터의 시연 방송은 끝나지 않는다.
 */
@Service
class BroadcastTimeLimit {

    static final Duration MAX_LIVE = Duration.ofHours(2);

    private static final Logger log = LoggerFactory.getLogger(BroadcastTimeLimit.class);

    private final BroadcastRepository broadcasts;
    private final BroadcastEnder ender;
    private final TransactionTemplate transaction;
    private final boolean limited;

    BroadcastTimeLimit(
            BroadcastRepository broadcasts,
            BroadcastEnder ender,
            TransactionTemplate transaction,
            Optional<VideoChannels> channels) {
        this.broadcasts = broadcasts;
        this.ender = ender;
        this.transaction = transaction;
        this.limited = channels.isPresent();
    }

    /** 저절로 끝날 때. 방송 중이 아니거나 제한이 없으면 {@code null}이다. */
    Instant endsAt(Broadcast broadcast) {
        return limited && broadcast.getStatus() == BroadcastStatus.LIVE
                ? broadcast.getStartedAt().plus(MAX_LIVE)
                : null;
    }

    /** 시간이 지난 방송을 끝낸다. 서버가 꺼진 동안 지난 것도 켜진 뒤 첫 차례에 끝난다. */
    void endOverdue() {
        if (!limited) {
            return;
        }
        broadcasts.findIdsLiveSince(Instant.now().minus(MAX_LIVE)).forEach(this::end);
    }

    private void end(long id) {
        try {
            transaction.executeWithoutResult(status ->
                    broadcasts
                            .findWithLockById(id)
                            .ifPresent(broadcast -> ender.end(broadcast, EndReason.TIME_LIMIT)));
            log.info("최대 방송 시간이 지난 방송을 끝냄: broadcastId={}", id);
        } catch (RuntimeException e) {
            // 하나가 실패해도 나머지는 끝낸다. 실패한 것은 다음 차례에 다시 한다.
            log.error("최대 방송 시간이 지난 방송을 끝내지 못함: broadcastId={}", id, e);
        }
    }
}
