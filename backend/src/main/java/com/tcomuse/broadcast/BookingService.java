package com.tcomuse.broadcast;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 기업이 방송을 만든다(R-701). 직접 켜거나 쇼호스트에게 맡긴다. 시각은 정하지 않고, 켤 때 시작한다. */
@Service
@Transactional
class BookingService {

    private final BroadcastRepository broadcasts;
    private final BookingStore store;

    BookingService(BroadcastRepository broadcasts, BookingStore store) {
        this.broadcasts = broadcasts;
        this.store = store;
    }

    @Transactional(readOnly = true)
    List<BookingStore.Host> hosts() {
        return store.findHosts();
    }

    MyBroadcastResponse book(long companyId, BookingRequest request) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        String title = request.title().strip();
        List<Long> productIds = request.productIds();
        if (request.aiHosted() && companyId != request.hostId()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "AI 방송은 기업이 직접 진행해 주세요.");
        }
        if (new HashSet<>(productIds).size() != productIds.size()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "같은 상품을 두 번 담을 수 없습니다.");
        }
        if (!store.lockProducts(companyId, productIds)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "상품을 찾을 수 없습니다.");
        }
        if (!store.lockHost(companyId, request.hostId())) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "쇼호스트를 찾을 수 없습니다.");
        }
        if (store.hasWaiting(companyId, request.hostId(), title)) {
            throw new BusinessException(ErrorCode.BROADCAST_EXISTS);
        }
        Broadcast broadcast =
                broadcasts.save(
                        new Broadcast(title, companyId, request.hostId(), now, request.aiHosted()));
        store.addProducts(broadcast.getId(), productIds);
        return MyBroadcastResponse.from(broadcast, null, null, null, ReplayManagement.NONE, false);
    }
}
