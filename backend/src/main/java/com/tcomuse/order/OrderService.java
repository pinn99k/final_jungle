package com.tcomuse.order;

import com.tcomuse.broadcast.BroadcastRepository;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.order.OrderController.OrderItemRequest;
import com.tcomuse.order.OrderController.OrderRequest;
import com.tcomuse.order.OrderController.OrderResponse;
import com.tcomuse.order.OrderStore.OptionPrice;
import com.tcomuse.order.OrderStore.SavedItem;
import com.tcomuse.order.OrderStore.SavedOrder;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class OrderService {

    private final OrderStore orders;
    private final BroadcastRepository broadcasts;

    OrderService(OrderStore orders, BroadcastRepository broadcasts) {
        this.orders = orders;
        this.broadcasts = broadcasts;
    }

    /** 주문, 재고, 주문 상품은 모두 저장되거나 하나도 저장되지 않는다. */
    @Transactional
    OrderResponse create(long buyerId, UUID requestId, OrderRequest request) {
        // 다시 온 요청이면 그사이 가격이 바뀌었거나 다 팔렸어도 처음의 답을 준다.
        Optional<SavedOrder> earlier = orders.find(buyerId, requestId);
        if (earlier.isPresent()) {
            return sameAnswer(earlier.get(), request);
        }

        // 여러 상품을 함께 사는 두 사람이 서로의 재고를 기다리다 멈추지 않게, 늘 같은 순서로 줄인다.
        List<OrderItemRequest> items =
                request.items().stream()
                        .sorted(Comparator.comparing(OrderItemRequest::optionId))
                        .toList();
        Map<Long, OptionPrice> prices = pricesOf(items);
        int totalAmount = totalOf(items, prices);
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        Long offsetMs =
                request.broadcastId() == null ? null : offsetIn(request.broadcastId(), prices, now);

        Optional<Long> orderId =
                orders.add(buyerId, requestId, request.broadcastId(), offsetMs, totalAmount, now);
        if (orderId.isEmpty()) {
            // 같은 순간에 온 같은 요청이 먼저 저장됐다.
            return sameAnswer(orders.find(buyerId, requestId).orElseThrow(), request);
        }
        for (OrderItemRequest item : items) {
            if (!orders.takeStock(item.optionId(), item.quantity())) {
                throw new BusinessException(ErrorCode.OUT_OF_STOCK);
            }
            orders.addItem(orderId.get(), prices.get(item.optionId()), item.quantity());
        }
        return new OrderResponse(orderId.get(), totalAmount, now);
    }

    private Map<Long, OptionPrice> pricesOf(List<OrderItemRequest> items) {
        List<Long> optionIds = items.stream().map(OrderItemRequest::optionId).toList();
        if (new HashSet<>(optionIds).size() != optionIds.size()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "같은 옵션은 한 번만 담습니다.");
        }
        Map<Long, OptionPrice> prices =
                orders.prices(optionIds).stream()
                        .collect(Collectors.toMap(OptionPrice::optionId, option -> option));
        if (prices.size() != optionIds.size()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "상품을 찾을 수 없습니다.");
        }
        return prices;
    }

    /** 낼 돈은 서버의 가격으로 계산한다. 화면이 보낸 가격은 본 값이 그대로인지 확인하는 데만 쓴다. */
    private static int totalOf(List<OrderItemRequest> items, Map<Long, OptionPrice> prices) {
        long total = 0;
        for (OrderItemRequest item : items) {
            int price = prices.get(item.optionId()).price();
            if (price != item.unitPrice()) {
                throw new BusinessException(ErrorCode.PRICE_CHANGED);
            }
            total += (long) price * item.quantity();
        }
        if (total > Integer.MAX_VALUE) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "한 번에 살 수 있는 금액을 넘었습니다.");
        }
        return (int) total;
    }

    /** 끝난 방송도 받는다. 방송이 끝나는 순간에 사던 사람을 막지 않기 위해서다(R-504). */
    private long offsetIn(long broadcastId, Map<Long, OptionPrice> prices, Instant now) {
        long offsetMs =
                broadcasts
                        .findById(broadcastId)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."))
                        .offsetMsAt(now);
        List<Long> productIds =
                prices.values().stream().map(OptionPrice::productId).distinct().toList();
        if (orders.countInBroadcast(broadcastId, productIds) != productIds.size()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "이 방송에 없는 상품입니다.");
        }
        return offsetMs;
    }

    private OrderResponse sameAnswer(SavedOrder order, OrderRequest request) {
        Set<SavedItem> requested =
                request.items().stream()
                        .map(item -> new SavedItem(item.optionId(), item.quantity()))
                        .collect(Collectors.toSet());
        boolean same =
                Objects.equals(order.broadcastId(), request.broadcastId())
                        && requested.equals(Set.copyOf(orders.items(order.orderId())));
        if (!same) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }
        return new OrderResponse(order.orderId(), order.totalAmount(), order.orderedAt());
    }
}
