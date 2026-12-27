package com.tcomuse.like;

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
 */
@Service
class LikeService {

    private final BroadcastRepository broadcasts;
    private final LikeStore likes;
    private final LikeBroadcaster broadcaster;

    LikeService(BroadcastRepository broadcasts, LikeStore likes, LikeBroadcaster broadcaster) {
        this.broadcasts = broadcasts;
        this.likes = likes;
        this.broadcaster = broadcaster;
    }

    LikeResponse get(long broadcastId, Optional<Long> memberId) {
        find(broadcastId);
        return new LikeResponse(
                likes.count(broadcastId),
                memberId.isPresent() && likes.exists(broadcastId, memberId.get()));
    }

    void like(long broadcastId, long memberId) {
        find(broadcastId).requireLive();
        likes.add(broadcastId, memberId, Instant.now());
        broadcaster.changed(broadcastId);
    }

    void cancel(long broadcastId, long memberId) {
        find(broadcastId).requireLive();
        likes.remove(broadcastId, memberId);
        broadcaster.changed(broadcastId);
    }

    private Broadcast find(long broadcastId) {
        return broadcasts
                .findById(broadcastId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."));
    }
}
