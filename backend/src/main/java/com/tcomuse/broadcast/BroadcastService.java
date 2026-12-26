package com.tcomuse.broadcast;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class BroadcastService {

    private final BroadcastRepository broadcasts;
    private final LiveBroadcastQuery liveBroadcasts;
    private final BroadcastVideoStore videos;
    private final BroadcastTimeLimit timeLimit;

    BroadcastService(
            BroadcastRepository broadcasts,
            LiveBroadcastQuery liveBroadcasts,
            BroadcastVideoStore videos,
            BroadcastTimeLimit timeLimit) {
        this.broadcasts = broadcasts;
        this.liveBroadcasts = liveBroadcasts;
        this.videos = videos;
        this.timeLimit = timeLimit;
    }

    List<LiveBroadcastResponse> live() {
        return liveBroadcasts.findAll();
    }

    BroadcastResponse get(long id) {
        return broadcasts
                .findById(id)
                .map(broadcast ->
                        BroadcastResponse.from(
                                broadcast, timeLimit.endsAt(broadcast), playbackUrl(broadcast)))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."));
    }

    private String playbackUrl(Broadcast broadcast) {
        return broadcast.getStatus() == BroadcastStatus.LIVE
                ? videos.findPlaybackUrl(broadcast.getId()).orElse(null)
                : null;
    }
}
