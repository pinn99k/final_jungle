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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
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

    /** 주문과 상품을 따로 읽는 사이에 취소돼도 금액과 취소한 때가 어긋나지 않게, 같은 시점의 것을 읽는다. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    MyOrderPageResponse findMine(long buyerId, long before) {
        return MyOrderPageResponse.of(
                myOrders.findBefore(buyerId, before, PAGE_SIZE + 1), PAGE_SIZE);
    }

    /** 남의 주문도 없는 주문과 똑같이 답한다. 다르게 답하면 그 번호의 주문이 있다는 것을 알려 주게 된다. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    MyOrderResponse findMyOrder(long buyerId, long orderId) {
        return myOrders.find(buyerId, orderId).orElseThrow(OrderService::noSuchOrder);
    }

    /** 주문, 주문 상품, 재고는 모두 저장되거나 하나도 저장되지 않는다. */
    @Transactional
    OrderResponse create(long buyerId, UUID requestId, OrderRequest request) {
        orders.waitForEarlierOrderOf(buyerId);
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
        Map<Long, Long> offsets = offsetsIn(items, prices, now);

        long orderId = orders.add(buyerId, requestId, totalAmount, now);
        for (OrderRequest.Item item : items) {
            orders.addItem(
                    orderId,
                    prices.get(item.optionId()),
                    item.quantity(),
                    item.broadcastId(),
                    offsets.get(item.broadcastId()));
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
                        offsets.keySet(),
                        items.stream().map(OrderRequest.Item::optionId).toList()));
        return new OrderResponse(orderId, totalAmount, now);
    }

    /** 고른 상품을 고른 수만큼 취소하고, 그만큼 재고를 돌려놓는다. 하나라도 취소할 수 없으면 모두 그대로 둔다. */
    @Transactional
    MyOrderResponse cancel(long buyerId, long orderId, UUID requestId, CancelRequest request) {
        long different =
                request.items().stream().map(CancelRequest.Item::orderItemId).distinct().count();
        if (different != request.items().size()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "같은 상품은 한 번만 적을 수 있습니다.");
        }
        if (!orders.waitForEarlierCancellationOf(buyerId, orderId)) {
            throw noSuchOrder();
        }
        Optional<Long> cancellationId =
                orders.addCancellation(
                        orderId, requestId, Instant.now().truncatedTo(ChronoUnit.MILLIS));
        if (cancellationId.isEmpty()) {
            // 답을 못 받아 다시 온 요청이다. 또 취소하면 3개 중 하나를 취소하려다 둘이 취소된다.
            requireSame(orders.canceledBy(orderId, requestId), request);
            return findMyOrder(buyerId, orderId);
        }

        // 살 때와 같은 순서로 재고를 잠가, 같은 상품들을 사는 사람과 서로 기다리다 멈추지 않는다.
        SortedMap<Long, Integer> returned = new TreeMap<>();
        for (CancelRequest.Item item : request.items()) {
            Long optionId =
                    orders.cancelItem(cancellationId.get(), orderId, item)
                            .orElseThrow(() ->
                                    new BusinessException(
                                            ErrorCode.INVALID_STATE,
                                            "남은 것보다 많이 취소할 수 없습니다. 주문을 다시 확인해 주세요."));
            returned.merge(optionId, item.quantity(), Integer::sum);
        }
        returned.forEach(orders::returnStock);
        MyOrderResponse order = findMyOrder(buyerId, orderId);
        events.publishEvent(
                new StocksChanged(
                        order.items().stream()
                                .map(MyOrderResponse.Item::broadcast)
                                .filter(Objects::nonNull)
                                .map(MyOrderResponse.Broadcast::id)
                                .collect(Collectors.toSet()),
                        List.copyOf(returned.keySet())));
        return order;
    }

    private static void requireSame(List<CancelRequest.Item> canceled, CancelRequest request) {
        if (canceled.size() != request.items().size() || !canceled.containsAll(request.items())) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }
    }

    private static BusinessException noSuchOrder() {
        return new BusinessException(ErrorCode.NOT_FOUND, "없는 주문입니다.");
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

    /** 산 방송마다, 그 방송의 어느 때인지. 방송과 상관없이 산 것은 들어 있지 않다. */
    private Map<Long, Long> offsetsIn(
            List<OrderRequest.Item> items, Map<Long, OptionPrice> prices, Instant now) {
        Map<Long, Set<Long>> productIds =
                items.stream()
                        .filter(item -> item.broadcastId() != null)
                        .collect(
                                Collectors.groupingBy(
                                        OrderRequest.Item::broadcastId,
                                        Collectors.mapping(
                                                item -> prices.get(item.optionId()).productId(),
                                                Collectors.toSet())));
        Map<Long, Long> offsets = new HashMap<>();
        productIds.forEach((id, products) -> offsets.put(id, offsetIn(id, products, now)));
        return offsets;
    }

    /** 방송이 끝나는 순간에 사던 사람을 막지 않게, 끝난 뒤에도 잠시 받는다(R-504). */
    private long offsetIn(long broadcastId, Set<Long> productIds, Instant now) {
        Broadcast broadcast =
                broadcasts
                        .findById(broadcastId)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."));
        broadcast.requireOrderable(now);
        if (orders.countInBroadcast(broadcastId, productIds) != productIds.size()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "이 방송에 없는 상품입니다.");
        }
        return broadcast.offsetMsAt(now);
    }

    private OrderResponse sameAnswer(SavedOrder order, OrderRequest request) {
        Set<SavedItem> requested =
                request.items().stream()
                        .map(item ->
                                new SavedItem(item.optionId(), item.broadcastId(), item.quantity()))
                        .collect(Collectors.toSet());
        if (!requested.equals(Set.copyOf(orders.items(order.orderId())))) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }
        if (order.canceled()) {
            // 처음의 답을 주면 이미 취소한 주문을 '주문했어요'라고 알리게 된다.
            throw new BusinessException(ErrorCode.ORDER_CANCELED);
        }
        return new OrderResponse(order.orderId(), order.totalAmount(), order.orderedAt());
    }
}
