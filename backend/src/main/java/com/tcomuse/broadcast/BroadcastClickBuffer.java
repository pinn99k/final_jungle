package com.tcomuse.broadcast;

import com.tcomuse.broadcast.BroadcastClickStore.Row;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import jakarta.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.LongAdder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 누름을 메모리에 모았다가 1초에 한 번 저장한다(결정 #278). 하나씩 저장하면 누름이 몰릴 때 주문까지 늦어진다.
 *
 * <p>서버가 갑자기 꺼지면 모으던 1초쯤의 누름은 사라진다. 배포처럼 정상으로 끌 때는 남은 것을 저장하고 꺼진다.
 */
@Component
class BroadcastClickBuffer {

    /** DB가 늦어져도 메모리를 다 쓰지 않게 하는 한도. */
    static final int LIMIT = 50_000;

    static final int BATCH = 1_000;

    private static final Logger log = LoggerFactory.getLogger(BroadcastClickBuffer.class);

    private final BroadcastClickStore store;
    private final BlockingQueue<Row> waiting = new LinkedBlockingQueue<>(LIMIT);

    /** 꺼냈지만 아직 저장하지 못한 것. waiting에 되돌리면 그사이 자리가 차서 버려질 수 있다. */
    private List<Row> pending = List.of();

    /** 거절한 수. 거절할 때마다 로그를 남기면 정작 DB가 왜 늦은지 적은 로그가 밀려난다. */
    private final LongAdder refused = new LongAdder();

    BroadcastClickBuffer(BroadcastClickStore store) {
        this.store = store;
    }

    /** 방송을 확인하려고 DB를 읽기 전에 부른다. 이미 다 찼으면 그 읽기도 주문이 쓸 DB 연결을 차지한다. */
    void requireRoom() {
        if (waiting.remainingCapacity() == 0) {
            refused.increment();
            throw new BusinessException(ErrorCode.CLICK_UNAVAILABLE);
        }
    }

    /** 한도까지 찼으면 DB가 이미 늦은 것이다. 여기서 바로 저장하면 주문이 쓸 DB 연결까지 차지하므로 거절한다. */
    void add(Row row) {
        if (!waiting.offer(row)) {
            refused.increment();
            throw new BusinessException(ErrorCode.CLICK_UNAVAILABLE);
        }
    }

    // 서버를 끌 때 부른 것이, 이미 저장하던 것이 끝난 뒤에 돌게 한 번에 하나만 돈다.
    @Scheduled(fixedDelay = 1_000, scheduler = "clickScheduler")
    synchronized void save() {
        long count = refused.sumThenReset();
        if (count > 0) {
            log.warn("자리가 다 차서 거절한 누름 {}개", count);
        }
        // 시작할 때 있던 만큼만 한다. 빌 때까지 돌면 저장하는 동안 온 몇 개를 쉬지 않고 따로 저장하게 된다.
        int left = pending.size() + waiting.size();
        while (left > 0) {
            if (pending.isEmpty()) {
                pending = new ArrayList<>(BATCH);
                waiting.drainTo(pending, Math.min(BATCH, left));
            }
            try {
                saveAll(pending);
            } catch (RuntimeException e) {
                // DB가 잠깐 답하지 않은 것이다. 저장됐는데 답만 못 받았어도 번호가 같아 두 번 남지 않는다.
                log.error("누름 {}개를 저장하지 못해 다음 차례에 다시 한다", pending.size(), e);
                return;
            }
            left -= pending.size();
            pending = List.of();
        }
    }

    /** DB의 규칙에 어긋나는 줄은 다시 해도 실패해 뒤의 것까지 막는다. 반씩 나눠 그 줄만 버린다. */
    private void saveAll(List<Row> rows) {
        try {
            store.addAll(rows);
        } catch (DataIntegrityViolationException e) {
            if (rows.size() == 1) {
                log.error("DB의 규칙에 어긋나 버린 누름 {}", rows.getFirst(), e);
                return;
            }
            int half = rows.size() / 2;
            saveAll(rows.subList(0, half));
            saveAll(rows.subList(half, rows.size()));
        }
    }

    /** 요청을 받는 일이 먼저 끝난 뒤에 불려서 새로 들어오는 것이 없다. */
    @PreDestroy
    synchronized void saveRest() {
        save();
        int lost = pending.size() + waiting.size();
        if (lost > 0) {
            log.error("서버를 끄면서 저장하지 못하고 버린 누름 {}개", lost);
        }
    }
}
