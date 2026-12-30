package com.tcomuse.order;

import com.tcomuse.global.realtime.RealtimeMessage;
import com.tcomuse.global.realtime.RealtimePublisher;
import com.tcomuse.order.OrderStore.ShownStock;
import com.tcomuse.product.ProductStocksChanged;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 팔리거나 기업이 바꾼 상품의 남은 수량을 1초에 한 번, 그 상품이 나오는 방송 중인 방송 모두에 보낸다(R-806, 결정 #205). 끝난 방송의 화면에서도 잠시 살 수
 * 있어서, 주문이 들어온 방송과 기업이 바꿀 때 팔고 있던 방송에는 끝났어도 보낸다.
 *
 * <p>주문마다 따로 보내면 순서가 뒤바뀌어, 다 팔렸는데 "1개 남음"에서 멈출 수 있다. 한 곳에서 지금 재고를 읽어 보내므로 마지막 소식이 DB와 같다.
 */
@Component
class StockBroadcaster {

    private static final Logger log = LoggerFactory.getLogger(StockBroadcaster.class);

    private final OrderStore orders;
    private final RealtimePublisher publisher;

    /** 아직 알리지 않은 것. 같은 방송에서 같은 옵션을 여럿이 사도 하나로 남는다. */
    private final Set<StocksTaken> changed = ConcurrentHashMap.newKeySet();

    StockBroadcaster(OrderStore orders, RealtimePublisher publisher) {
        this.orders = orders;
        this.publisher = publisher;
    }

    record Stock(long optionId, int stock) {}

    record Stocks(List<Stock> stocks) {}

    /**
     * 저장이 끝난 뒤에 불린다. 끝나기 전에 적으면 줄이기 전의 재고를 읽어 보낼 수 있다.
     *
     * <p>저장됐다는 답만 못 받고 연결이 끊긴 때에도 불리게 AFTER_COMMIT을 쓰지 않는다. 되돌려졌더라도 지금 재고를 한 번 더 보낼 뿐이다.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMPLETION)
    void changed(StocksTaken taken) {
        changed.add(taken);
    }

    /** 기업이 재고를 바꿨다. 방금 끝난 방송의 화면에서도 아직 살 수 있어, 그 화면의 남은 수량도 바꾼다. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMPLETION)
    void changed(ProductStocksChanged stocks) {
        changed.add(new StocksTaken(null, stocks.optionIds()));
        for (Long broadcastId : stocks.broadcastIds()) {
            changed.add(new StocksTaken(broadcastId, stocks.optionIds()));
        }
    }

    @Scheduled(fixedDelay = 1_000, scheduler = "stockScheduler")
    void sendChanged() {
        List<StocksTaken> batch = List.copyOf(changed);
        if (batch.isEmpty()) {
            return;
        }
        // 읽기 전에 먼저 지운다. 읽는 동안 팔리면 다시 들어와 다음 차례에 간다.
        batch.forEach(changed::remove);
        Set<Long> optionIds =
                batch.stream()
                        .flatMap(taken -> taken.optionIds().stream())
                        .collect(Collectors.toSet());
        Set<Long> orderedIn =
                batch.stream()
                        .map(StocksTaken::broadcastId)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet());
        try {
            Map<Long, List<Stock>> byBroadcast =
                    orders.stocksShown(optionIds, orderedIn).stream()
                            .collect(
                                    Collectors.groupingBy(
                                            ShownStock::broadcastId,
                                            Collectors.mapping(
                                                    shown ->
                                                            new Stock(
                                                                    shown.optionId(),
                                                                    shown.stock()),
                                                    Collectors.toList())));
            byBroadcast.forEach((broadcastId, stocks) ->
                    publisher.toBroadcast(
                            new RealtimeMessage("STOCK_CHANGED", broadcastId, new Stocks(stocks))));
        } catch (RuntimeException e) {
            // DB가 잠깐 답하지 않아도 마지막 재고는 가야 한다. 다음 차례에 다시 한다.
            changed.addAll(batch);
            log.error("남은 수량을 보내지 못함: optionIds={}", optionIds, e);
        }
    }
}
