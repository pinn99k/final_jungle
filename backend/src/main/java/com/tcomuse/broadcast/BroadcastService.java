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

    BroadcastService(BroadcastRepository broadcasts, LiveBroadcastQuery liveBroadcasts) {
        this.broadcasts = broadcasts;
        this.liveBroadcasts = liveBroadcasts;
    }

    List<LiveBroadcastResponse> live() {
        return liveBroadcasts.findAll();
    }

    BroadcastResponse get(long id) {
        return broadcasts
                .findById(id)
                .map(BroadcastResponse::from)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."));
    }
}
