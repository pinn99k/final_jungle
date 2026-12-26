package com.tcomuse.broadcast;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 기업이 방송을 예약한다(R-701). */
@Service
@Transactional
class BookingService {

    // 연도를 잘못 적은 예약을 막는다.
    private static final Duration FARTHEST = Duration.ofDays(365);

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
        Instant scheduledAt = checkedTime(request.scheduledAt(), now);
        List<Long> productIds = request.productIds();
        if (new HashSet<>(productIds).size() != productIds.size()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "같은 상품을 두 번 담을 수 없습니다.");
        }
        if (!store.ownsAll(companyId, productIds)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "상품을 찾을 수 없습니다.");
        }
        if (!store.lockHost(request.hostId())) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "쇼호스트를 찾을 수 없습니다.");
        }
        if (store.hasBroadcastAt(request.hostId(), scheduledAt)) {
            throw new BusinessException(ErrorCode.HOST_BUSY);
        }
        Broadcast broadcast =
                broadcasts.save(
                        new Broadcast(
                                request.title().strip(),
                                companyId,
                                request.hostId(),
                                scheduledAt,
                                now));
        store.addProducts(broadcast.getId(), productIds);
        return MyBroadcastResponse.from(broadcast);
    }

    /** 화면이 분까지만 고르므로 분으로 맞춘다. 그래야 '지금'도 고를 수 있고 같은 시각인지 견줄 수 있다. */
    private static Instant checkedTime(Instant asked, Instant now) {
        if (asked.isBefore(now.truncatedTo(ChronoUnit.MINUTES))) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "지난 시각에는 예약할 수 없습니다.");
        }
        if (asked.isAfter(now.plus(FARTHEST))) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "1년 안의 시각을 골라 주세요.");
        }
        return asked.truncatedTo(ChronoUnit.MINUTES);
    }
}
