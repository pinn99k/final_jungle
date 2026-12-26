package com.tcomuse.broadcast;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class BroadcastService {

    private final BroadcastRepository broadcasts;

    BroadcastService(BroadcastRepository broadcasts) {
        this.broadcasts = broadcasts;
    }

    BroadcastResponse get(long id) {
        return broadcasts
                .findById(id)
                .map(BroadcastResponse::from)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."));
    }
}
