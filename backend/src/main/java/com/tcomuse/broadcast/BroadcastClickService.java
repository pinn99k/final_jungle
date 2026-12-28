package com.tcomuse.broadcast;

import com.tcomuse.broadcast.BroadcastClickController.Click;
import com.tcomuse.broadcast.BroadcastClickStore.Row;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;

/** 손님이 상품을 누른 것과 장면을 본 것을 받는다(R-001, 결정 #278). 저장은 {@link BroadcastClickBuffer}가 모아서 한다. */
@Service
class BroadcastClickService {

    /** 누를 때마다 방송과 상품을 DB에서 읽으면 누름이 몰릴 때 주문까지 늦어진다. */
    private static final Duration KEEP = Duration.ofSeconds(1);

    /** 다시 읽지 못할 때 앞에 읽은 것을 쓰는 한도. 끝난 뒤 5분은 받으므로, 그사이 방송이 끝났어도 틀리지 않는다. */
    private static final Duration STALE = Duration.ofMinutes(4);

    private record Known(Broadcast broadcast, Set<Long> productIds, Instant until) {}

    private final BroadcastRepository broadcasts;
    private final BroadcastProductStore products;
    private final BroadcastClickBuffer buffer;
    private final ConcurrentHashMap<Long, Known> known = new ConcurrentHashMap<>();
    private final Set<Long> reading = ConcurrentHashMap.newKeySet();

    BroadcastClickService(
            BroadcastRepository broadcasts,
            BroadcastProductStore products,
            BroadcastClickBuffer buffer) {
        this.broadcasts = broadcasts;
        this.products = products;
        this.buffer = buffer;
    }

    void add(long broadcastId, Click click) {
        add(broadcastId, click, Instant.now());
    }

    void add(long broadcastId, Click click, Instant now) {
        buffer.requireRoom();
        Known found = find(broadcastId, now);
        // 기억하는 동안 5분이 지날 수 있어 누를 때마다 본다.
        found.broadcast().requireOrderable(now);
        if (!found.productIds().contains(click.productId())) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "이 방송에 없는 상품입니다.");
        }
        buffer.add(
                new Row(
                        click.clickId(),
                        broadcastId,
                        click.productId(),
                        click.type().name(),
                        click.visitorId(),
                        now,
                        found.broadcast().offsetMsAt(now)));
    }

    /**
     * 여러 명이 한꺼번에 눌러도 DB에는 방송마다 한 명만 묻는다.
     *
     * <p>다시 읽는 동안 나머지는 앞에 읽은 것을 쓴다. DB가 멈췄을 때 모두 기다리면 주문을 받을 자리까지 차지한다.
     */
    private Known find(long broadcastId, Instant now) {
        Known kept = known.get(broadcastId);
        if (kept == null || !now.isBefore(kept.until().plus(STALE))) {
            if (kept != null) {
                known.remove(broadcastId, kept);
            }
            return known.computeIfAbsent(broadcastId, this::read);
        }
        if (now.isBefore(kept.until()) || !reading.add(broadcastId)) {
            return kept;
        }
        try {
            Known fresh = read(broadcastId);
            known.put(broadcastId, fresh);
            known.values().removeIf(each -> !now.isBefore(each.until()));
            return fresh;
        } finally {
            reading.remove(broadcastId);
        }
    }

    private Known read(long broadcastId) {
        Broadcast broadcast =
                broadcasts
                        .findById(broadcastId)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."));
        if (broadcast.getStatus() == BroadcastStatus.SCHEDULED) {
            // 켜기 전의 방송은 기억하지 않는다. 기억하면 막 켠 방송의 첫 1초를 받지 못한다.
            throw new BusinessException(ErrorCode.INVALID_STATE, "아직 시작하지 않은 방송입니다.");
        }
        Set<Long> productIds = products.findIds(broadcastId);
        return new Known(broadcast, productIds, Instant.now().plus(KEEP));
    }
}
