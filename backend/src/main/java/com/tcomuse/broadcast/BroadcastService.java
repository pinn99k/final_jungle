package com.tcomuse.broadcast;

import com.tcomuse.broadcast.BroadcastEventStore.CurrentProduct;
import com.tcomuse.broadcast.BroadcastQuery.MineRow;
import com.tcomuse.broadcast.BroadcastQuery.ReportRow;
import com.tcomuse.broadcast.BroadcastResponses.Detail;
import com.tcomuse.broadcast.BroadcastResponses.EndNotice;
import com.tcomuse.broadcast.BroadcastResponses.Ended;
import com.tcomuse.broadcast.BroadcastResponses.LiveItem;
import com.tcomuse.broadcast.BroadcastResponses.Product;
import com.tcomuse.broadcast.BroadcastResponses.Report;
import com.tcomuse.broadcast.BroadcastResponses.Started;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.realtime.RealtimeMessage;
import com.tcomuse.global.realtime.RealtimePublisher;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class BroadcastService {

    private final BroadcastRepository broadcasts;
    private final BroadcastQuery query;
    private final BroadcastEventStore events;
    private final RealtimePublisher publisher;

    BroadcastService(
            BroadcastRepository broadcasts,
            BroadcastQuery query,
            BroadcastEventStore events,
            RealtimePublisher publisher) {
        this.broadcasts = broadcasts;
        this.query = query;
        this.events = events;
        this.publisher = publisher;
    }

    List<LiveItem> live() {
        return query.live().stream().map(LiveItem::from).toList();
    }

    List<MineRow> mine(long memberId) {
        return query.mine(memberId);
    }

    Detail get(long id) {
        Broadcast broadcast = find(id);
        return new Detail(
                id,
                broadcast.getTitle(),
                broadcast.getStatus(),
                query.hostNickname(id),
                broadcast.getStartedAt(),
                broadcast.getEndedAt(),
                broadcast.getEndReason(),
                events.currentProduct(id).orElse(null),
                Product.from(query.products(id)));
    }

    @Transactional
    void enter(long id, UUID visitorId, Long memberId) {
        Broadcast broadcast = find(id);
        broadcast.requireLive();
        Instant now = now();
        events.entered(id, visitorId, memberId, now, broadcast.offsetMsAt(now));
    }

    @Transactional
    Started start(long id, long hostId) {
        Broadcast broadcast = findOwnForUpdate(id, hostId);
        Instant now = now();
        if (broadcast.start(now)) {
            events.started(id, now);
        }
        return new Started(broadcast.getStatus(), broadcast.getStartedAt());
    }

    /** 방송 줄을 잠근 채 적으므로, 나중에 바꾼 상품의 {@code eventId}가 늘 더 크다. */
    @Transactional
    CurrentProduct changeProduct(long id, long hostId, long productId) {
        Broadcast broadcast = findOwnForUpdate(id, hostId);
        broadcast.requireLive();
        if (!query.hasProduct(id, productId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "이 방송에 없는 상품입니다.");
        }
        Optional<CurrentProduct> showing = events.currentProduct(id);
        if (showing.isPresent() && showing.get().productId() == productId) {
            return showing.get();
        }
        Instant now = now();
        CurrentProduct changed =
                events.productChanged(id, productId, now, broadcast.offsetMsAt(now));
        publisher.toBroadcast(new RealtimeMessage("PRODUCT_CHANGED", id, changed));
        return changed;
    }

    @Transactional
    Ended end(long id, long hostId) {
        Broadcast broadcast = findOwnForUpdate(id, hostId);
        Instant now = now();
        if (broadcast.end(now, EndReason.HOST)) {
            events.ended(id, now, broadcast.offsetMsAt(now));
            publisher.toBroadcast(
                    new RealtimeMessage(
                            "BROADCAST_ENDED",
                            id,
                            new EndNotice(broadcast.getEndedAt(), broadcast.getEndReason())));
        }
        return new Ended(broadcast.getStatus(), broadcast.getEndedAt(), broadcast.getEndReason());
    }

    Report report(long id, long memberId, boolean admin) {
        ReportRow row = query.report(id, memberId, admin).orElseThrow(BroadcastService::notFound);
        return new Report(
                row.visitorCount(), row.orderCount(), row.salesAmount(), find(id).getEndReason());
    }

    private Broadcast find(long id) {
        return broadcasts.findById(id).orElseThrow(BroadcastService::notFound);
    }

    // 맡지 않은 방송은 없는 방송과 똑같이 답한다. 번호를 넣어 보며 남의 방송을 알아낼 수 없다.
    private Broadcast findOwnForUpdate(long id, long hostId) {
        return broadcasts.findOwnForUpdate(id, hostId).orElseThrow(BroadcastService::notFound);
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다.");
    }

    // DB는 마이크로초까지만 저장한다. 답과 다시 읽은 값이 달라지지 않게 밀리초로 자른다.
    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MILLIS);
    }
}
