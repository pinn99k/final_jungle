package com.tcomuse.broadcast;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class BroadcastService {

    private final BroadcastRepository broadcasts;

    BroadcastService(BroadcastRepository broadcasts) {
        this.broadcasts = broadcasts;
    }

    @Transactional
    public BroadcastResponse create(String title, long memberId) {
        return BroadcastResponse.from(broadcasts.save(new Broadcast(title, memberId, now())));
    }

    /** 최근에 만든 순서로 최대 100개. {@code status}가 {@code null}이면 모든 상태를 준다. */
    public List<BroadcastResponse> list(BroadcastStatus status) {
        List<Broadcast> found =
                status == null
                        ? broadcasts.findTop100ByOrderByIdDesc()
                        : broadcasts.findTop100ByStatusOrderByIdDesc(status);
        return found.stream().map(BroadcastResponse::from).toList();
    }

    public BroadcastResponse get(long id) {
        return BroadcastResponse.from(
                broadcasts.findById(id).orElseThrow(BroadcastService::notFound));
    }

    @Transactional
    public BroadcastResponse start(long id, long memberId) {
        Broadcast broadcast = findOwnForUpdate(id, memberId);
        broadcast.start(now());
        return BroadcastResponse.from(broadcast);
    }

    @Transactional
    public BroadcastResponse end(long id, long memberId) {
        Broadcast broadcast = findOwnForUpdate(id, memberId);
        broadcast.end(now());
        return BroadcastResponse.from(broadcast);
    }

    private Broadcast findOwnForUpdate(long id, long memberId) {
        Broadcast broadcast =
                broadcasts.findByIdForUpdate(id).orElseThrow(BroadcastService::notFound);
        if (!broadcast.isHostedBy(memberId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "이 방송의 쇼호스트만 할 수 있습니다.");
        }
        return broadcast;
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다.");
    }

    /** 연동 계약 v0 1장: 시각은 밀리초까지만 쓴다. */
    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MILLIS);
    }
}
