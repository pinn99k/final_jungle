package com.tcomuse.like;

import com.tcomuse.auth.ActiveMembers;
import com.tcomuse.broadcast.AiTrialGate;
import com.tcomuse.broadcast.Broadcast;
import com.tcomuse.broadcast.BroadcastRepository;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * 누르기와 취소는 몇 번을 해도 결과가 같다. 두 번 누른 요청이나 다시 보낸 요청이 수를 바꾸지 않는다.
 *
 * <p>트랜잭션으로 묶지 않는다. 저장은 SQL 한 줄이라 그 줄이 끝나면 커밋되어 있다. 묶으면 {@link LikeBroadcaster}가 커밋되기 전의 수를 세어 보낼 수
 * 있다.
 *
 * <p>방송이 끝나는 바로 그 순간에 온 좋아요는 들어갈 수 있다. 막으려면 누를 때마다 방송 줄을 잠가야 해서 그냥 둔다. 수는 맞고 소식도 간다.
 */
@Service
class LikeService {

    private final BroadcastRepository broadcasts;
    private final LikeStore likes;
    private final LikeBroadcaster broadcaster;
    private final AiTrialGate gate;
    private final ActiveMembers activeMembers;

    LikeService(
            BroadcastRepository broadcasts,
            LikeStore likes,
            LikeBroadcaster broadcaster,
            AiTrialGate gate,
            ActiveMembers activeMembers) {
        this.activeMembers = activeMembers;
        this.broadcasts = broadcasts;
        this.likes = likes;
        this.broadcaster = broadcaster;
        this.gate = gate;
    }

    LikeResponse get(long broadcastId, Optional<Long> memberId) {
        find(broadcastId, memberId);
        return likes.read(broadcastId, memberId.orElse(null));
    }

    void like(long broadcastId, long memberId) {
        find(broadcastId, Optional.of(memberId)).requireLive();
        // 시간이 지난 임시 계정에는 눌렀다고 답하지 않는다.
        activeMembers.requireNotExpired(memberId);
        likes.add(broadcastId, memberId, Instant.now());
        broadcaster.changed(broadcastId);
    }

    void cancel(long broadcastId, long memberId) {
        find(broadcastId, Optional.of(memberId)).requireLive();
        likes.remove(broadcastId, memberId);
        broadcaster.changed(broadcastId);
    }

    private Broadcast find(long broadcastId, Optional<Long> memberId) {
        return broadcasts
                .findById(broadcastId)
                .filter(broadcast -> !gate.hides(broadcast, memberId))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."));
    }
}
