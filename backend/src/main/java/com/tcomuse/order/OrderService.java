package com.tcomuse.order;

import com.tcomuse.broadcast.Broadcast;
import com.tcomuse.broadcast.BroadcastRepository;
import com.tcomuse.cart.CartService;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.order.OrderStore.OptionPrice;
import com.tcomuse.order.OrderStore.SavedItem;
import com.tcomuse.order.OrderStore.SavedOrder;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 사고, 산 것을 다시 보고, 취소한다(R-803, R-804, R-805, R-807, R-808, R-819). */
@Service
class OrderService {

    private static final int PAGE_SIZE = 30;

    private final OrderStore orders;
    private final MyOrderQuery myOrders;
    private final BroadcastRepository broadcasts;
    private final CartService cart;
    private final ApplicationEventPublisher events;

    OrderService(
            OrderStore orders,
            MyOrderQuery myOrders,
            BroadcastRepository broadcasts,
            CartService cart,
            ApplicationEventPublisher events) {
        this.orders = orders;
        this.myOrders = myOrders;
        this.broadcasts = broadcasts;
        this.cart = cart;
        this.events = events;
    }

    MyOrderPageResponse findMine(long buyerId, long before) {
        return MyOrderPageResponse.of(
                myOrders.findBefore(buyerId, before, PAGE_SIZE + 1), PAGE_SIZE);
    }

    /** 남의 주문도 없는 주문과 똑같이 답한다. 다르게 답하면 그 번호의 주문이 있다는 것을 알려 주게 된다. */
    MyOrderResponse findMyOrder(long buyerId, long orderId) {
        return myOrders.find(buyerId, orderId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "없는 주문입니다."));
    }

    /** 주문, 주문 상품, 재고는 모두 저장되거나 하나도 저장되지 않는다. */
    @Transactional
    OrderResponse create(long buyerId, UUID requestId, OrderRequest request) {
        // 답을 못 받아 다시 온 요청이면, 그사이 가격이 바뀌었거나 다 팔렸어도 처음의 답을 준다.
        Optional<SavedOrder> earlier = orders.find(buyerId, requestId);
        if (earlier.isPresent()) {
            return sameAnswer(earlier.get(), request);
        }

        // 여러 상품을 함께 사는 두 사람이 서로의 재고를 기다리다 멈추지 않게, 늘 같은 순서로 줄인다.
        List<OrderRequest.Item> items =
                request.items().stream()
                        .sorted(Comparator.comparing(OrderRequest.Item::optionId))
                        .toList();
        Map<Long, OptionPrice> prices = pricesOf(items);
        int totalAmount = totalOf(items, prices);
        // DB는 마이크로초까지만 적는다. 다시 온 요청에도 같은 시각을 주려고 자른다.
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        Long offsetMs =
                request.broadcastId() == null ? null : offsetIn(request.broadcastId(), prices, now);

        Optional<Long> orderId =
                orders.add(buyerId, requestId, request.broadcastId(), offsetMs, totalAmount, now);
        if (orderId.isEmpty()) {
            // 같은 순간에 온 같은 요청이 먼저 저장됐다.
            return sameAnswer(orders.find(buyerId, requestId).orElseThrow(), request);
        }
        for (OrderRequest.Item item : items) {
            orders.addItem(orderId.get(), prices.get(item.optionId()), item.quantity());
            if (request.fromCart()) {
                cart.take(buyerId, item.optionId(), item.quantity());
            }
        }
        // 재고를 빼면 그 상품의 재고 행이 트랜잭션이 끝날 때까지 잠겨, 같은 상품을 사는 다음 사람이 기다린다.
        // 잠기는 시간을 줄이려고 맨 마지막에 뺀다.
        for (OrderRequest.Item item : items) {
            if (!orders.takeStock(item.optionId(), item.quantity())) {
                throw new BusinessException(ErrorCode.OUT_OF_STOCK);
            }
        }
        events.publishEvent(
                new StocksChanged(
                        request.broadcastId(),
                        items.stream().map(OrderRequest.Item::optionId).toList()));
        return new OrderResponse(orderId.get(), totalAmount, now);
    }

    /** 주문을 통째로 취소하고 재고를 돌려놓는다. 이미 취소한 주문이면 아무것도 하지 않고 같은 답을 준다. */
    @Transactional
    MyOrderResponse cancel(long buyerId, long orderId) {
        // 두 번 눌러도 한 요청만 참을 받는다. 재고는 그 요청에서 한 번만 돌아간다.
        boolean canceledNow =
                orders.cancel(buyerId, orderId, Instant.now().truncatedTo(ChronoUnit.MILLIS));
        MyOrderResponse order = findMyOrder(buyerId, orderId);
        if (canceledNow) {
            // 살 때와 같은 순서로 잠가, 같은 상품들을 사는 사람과 서로 기다리다 멈추지 않는다.
            List<SavedItem> items =
                    orders.items(orderId).stream()
                            .sorted(Comparator.comparing(SavedItem::optionId))
                            .toList();
            for (SavedItem item : items) {
                orders.returnStock(item.optionId(), item.quantity());
            }
            events.publishEvent(
                    new StocksChanged(
                            order.broadcast() == null ? null : order.broadcast().id(),
                            items.stream().map(SavedItem::optionId).toList()));
        }
        return order;
    }

    private Map<Long, OptionPrice> pricesOf(List<OrderRequest.Item> items) {
        Set<Long> optionIds =
                items.stream().map(OrderRequest.Item::optionId).collect(Collectors.toSet());
        if (optionIds.size() != items.size()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "같은 옵션은 한 번만 담을 수 있습니다.");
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
    private static int totalOf(List<OrderRequest.Item> items, Map<Long, OptionPrice> prices) {
        long total = 0;
        for (OrderRequest.Item item : items) {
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

    /** 방송이 끝나는 순간에 사던 사람을 막지 않게, 끝난 뒤에도 잠시 받는다(R-504). */
    private long offsetIn(long broadcastId, Map<Long, OptionPrice> prices, Instant now) {
        Broadcast broadcast =
                broadcasts
                        .findById(broadcastId)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."));
        broadcast.requireOrderable(now);
        Set<Long> productIds =
                prices.values().stream().map(OptionPrice::productId).collect(Collectors.toSet());
        if (orders.countInBroadcast(broadcastId, productIds) != productIds.size()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "이 방송에 없는 상품입니다.");
        }
        return broadcast.offsetMsAt(now);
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
        if (order.canceledAt() != null) {
            // 처음의 답을 주면 이미 취소한 주문을 '주문했어요'라고 알리게 된다.
            throw new BusinessException(ErrorCode.ORDER_CANCELED);
        }
        return new OrderResponse(order.orderId(), order.totalAmount(), order.orderedAt());
    }
}
