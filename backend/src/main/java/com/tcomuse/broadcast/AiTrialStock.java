package com.tcomuse.broadcast;

import com.tcomuse.global.realtime.RealtimeMessage;
import com.tcomuse.global.realtime.RealtimePublisher;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * 시험 방송 안에서만 바꾼 재고(R-1005). 진짜 재고는 건드리지 않아, 시험하는 동안에도 가게에서는 그대로 팔리고 끝난 뒤 되돌릴 것이 없다. 임시(#315): 서버 한
 * 대의 메모리에 있다.
 */
@Component
class AiTrialStock {

    record Stock(long optionId, int stock) {}

    /** 소식 {@code STOCK_CHANGED}에 담는 것. 누가 샀을 때와 같다. */
    record Stocks(List<Stock> stocks) {}

    private final RealtimePublisher publisher;

    /** 방송 번호마다, 바꾼 옵션의 수량. */
    private final Map<Long, Map<Long, Integer>> changed = new ConcurrentHashMap<>();

    AiTrialStock(RealtimePublisher publisher) {
        this.publisher = publisher;
    }

    /** 바꾼 수량을 덮은 상품. 바꾼 것이 없으면 그대로다. */
    List<BroadcastProduct> over(long broadcastId, List<BroadcastProduct> products) {
        Map<Long, Integer> mine = changed.get(broadcastId);
        if (mine == null) {
            return products;
        }
        return products.stream()
                .map(product ->
                        product.withOptions(
                                product.options().stream()
                                        .map(option ->
                                                option.withStock(
                                                        mine.getOrDefault(
                                                                option.id(), option.stock())))
                                        .toList()))
                .toList();
    }

    /** 앞에서 바꾼 것에 더한다. {@code stocks}가 비어 있으면 모두 되돌린다. */
    void change(long broadcastId, List<Stock> stocks, List<BroadcastProduct> real) {
        if (stocks.isEmpty()) {
            changed.remove(broadcastId);
        } else {
            Map<Long, Integer> mine =
                    changed.computeIfAbsent(broadcastId, id -> new ConcurrentHashMap<>());
            stocks.forEach(each -> mine.put(each.optionId(), each.stock()));
        }
        List<Stock> shown =
                over(broadcastId, real).stream()
                        .flatMap(product -> product.options().stream())
                        .map(option -> new Stock(option.id(), option.stock()))
                        .toList();
        publisher.toBroadcast(new RealtimeMessage("STOCK_CHANGED", broadcastId, new Stocks(shown)));
    }

    void forget(long broadcastId) {
        changed.remove(broadcastId);
    }
}
