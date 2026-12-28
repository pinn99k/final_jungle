package com.tcomuse.broadcast;

import com.tcomuse.broadcast.BroadcastClickController.Click;
import com.tcomuse.broadcast.BroadcastClickStore.Row;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;

/** 손님이 상품을 누른 것과 장면을 본 것을 받는다(R-001, 결정 #278). 저장은 {@link BroadcastClickBuffer}가 모아서 한다. */
@Service
class BroadcastClickService {

    private static final Logger log = LoggerFactory.getLogger(BroadcastClickService.class);

    /** 누를 때마다 방송과 상품을 DB에서 읽으면 누름이 몰릴 때 주문까지 늦어진다. */
    private static final Duration KEEP = Duration.ofSeconds(1);

    /** 다시 읽지 못할 때 앞에 읽은 것을 쓰는 한도. 끝난 뒤 5분은 받으므로, 그사이 방송이 끝났어도 틀리지 않는다. */
    private static final Duration STALE = Duration.ofMinutes(4);

    /** until이 지나면 다시 읽고, last가 지나면 다시 읽지 못해도 더는 쓰지 않는다. */
    private record Known(Broadcast broadcast, Set<Long> productIds, Instant until, Instant last) {}

    private final BroadcastRepository broadcasts;
    private final BroadcastProductStore products;
    private final BroadcastClickBuffer buffer;
    private final ConcurrentHashMap<Long, Known> known = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, FutureTask<Known>> reading = new ConcurrentHashMap<>();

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
        if (kept != null && now.isBefore(kept.until())) {
            return kept;
        }
        FutureTask<Known> mine = new FutureTask<>(() -> refresh(broadcastId, now));
        FutureTask<Known> running = reading.putIfAbsent(broadcastId, mine);
        if (running == null) {
            try {
                mine.run();
            } finally {
                reading.remove(broadcastId);
            }
            return resultOf(mine);
        }
        if (kept != null && now.isBefore(kept.last())) {
            return kept;
        }
        // 쓸 것이 없으면 먼저 읽는 사람의 답을 함께 쓴다. 실패도 함께 받아야 한 명씩 차례로 다시 기다리지 않는다.
        return resultOf(running);
    }

    Known refresh(long broadcastId, Instant now) {
        Known kept = known.get(broadcastId);
        if (kept != null && now.isBefore(kept.until())) {
            // 이 사람이 차례를 얻기 직전에 앞사람이 다 읽었다.
            return kept;
        }
        Known next;
        try {
            next = read(broadcastId);
        } catch (DataAccessException | TransactionException e) {
            if (kept == null || !now.isBefore(kept.last())) {
                throw e;
            }
            // 1초 뒤에 다시 읽는다. 누를 때마다 다시 읽으면 멈춘 DB를 기다리는 사람이 는다.
            log.warn("방송 {}을 다시 읽지 못해 앞에 읽은 것으로 누름을 받는다", broadcastId, e);
            next =
                    new Known(
                            kept.broadcast(),
                            kept.productIds(),
                            Instant.now().plus(KEEP),
                            kept.last());
        }
        known.put(broadcastId, next);
        // 1초가 지났어도 다른 요청이 다시 읽는 중이면 아직 쓴다. 더는 쓰지 않는 것만 지운다.
        known.values().removeIf(each -> !now.isBefore(each.last()));
        return next;
    }

    private static Known resultOf(FutureTask<Known> task) {
        try {
            return task.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("방송을 읽기를 기다리다 멈췄다", e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            throw new IllegalStateException(e.getCause());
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
        Instant until = Instant.now().plus(KEEP);
        return new Known(broadcast, productIds, until, until.plus(STALE));
    }
}
