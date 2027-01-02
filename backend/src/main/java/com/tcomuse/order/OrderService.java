package com.tcomuse.order;

import com.tcomuse.address.AddressResponse;
import com.tcomuse.address.AddressService;
import com.tcomuse.auth.ActiveMembers;
import com.tcomuse.broadcast.Broadcast;
import com.tcomuse.broadcast.BroadcastRepository;
import com.tcomuse.cart.CartService;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.order.OrderResponse.ToPay;
import com.tcomuse.order.OrderStore.OptionPrice;
import com.tcomuse.order.OrderStore.OrderStatus;
import com.tcomuse.order.OrderStore.SavedItem;
import com.tcomuse.order.OrderStore.SavedOrder;
import java.time.Duration;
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

    /** 결제하는 동안 재고를 잡아 두는 시간(결정 #336). */
    static final Duration HOLD = Duration.ofMinutes(10);

    /** 토스가 받는 주문 이름은 100자까지다. 뒤에 붙는 ' 외 19건'의 자리를 남긴다. */
    private static final int MAX_NAME = 90;

    /** 토스가 카드로 받는 가장 적은 금액. 상품의 가격도 여기부터지만, 그 전에 더 싸게 올린 상품이 있을 수 있다. */
    private static final int MIN_AMOUNT = 100;

    private final OrderStore orders;
    private final PaymentStore payments;
    private final TossClient toss;
    private final MyOrderQuery myOrders;
    private final BroadcastRepository broadcasts;
    private final CartService cart;
    private final ApplicationEventPublisher events;
    private final ActiveMembers activeMembers;
    private final AddressService addresses;

    OrderService(
            OrderStore orders,
            PaymentStore payments,
            TossClient toss,
            MyOrderQuery myOrders,
            BroadcastRepository broadcasts,
            CartService cart,
            ApplicationEventPublisher events,
            ActiveMembers activeMembers,
            AddressService addresses) {
        this.orders = orders;
        this.payments = payments;
        this.toss = toss;
        this.myOrders = myOrders;
        this.broadcasts = broadcasts;
        this.cart = cart;
        this.events = events;
        this.activeMembers = activeMembers;
        this.addresses = addresses;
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

    /**
     * 살 것을 정하고 재고를 잡는다. 산 것이 되는 때는 {@link PaymentService#confirm}으로 결제가 끝났을 때다. 주문, 주문 상품, 재고는 모두
     * 저장되거나 하나도 저장되지 않는다.
     */
    @Transactional
    OrderResponse create(long buyerId, UUID requestId, OrderRequest request) {
        if (!orders.waitForEarlierOrderOf(buyerId)) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        // 답을 못 받아 다시 온 요청이면, 그사이 가격이 바뀌었거나 다 팔렸거나 배송지를 고쳤어도 처음의 답을 준다.
        Optional<SavedOrder> earlier = orders.find(buyerId, requestId);
        if (earlier.isPresent()) {
            return sameAnswer(earlier.get(), request);
        }
        // 시간이 지난 임시 계정은 새로 주문하지 못한다(#485). 앞서 보낸 것의 답은 위에서 준다.
        activeMembers.requireActive(buyerId);

        if (request.delivery() == null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "받는 곳을 골라 주세요.");
        }
        AddressResponse delivery =
                addresses.requireSeen(
                        buyerId, request.delivery().addressId(), request.delivery().version());

        if (!toss.isReady()) {
            throw new BusinessException(ErrorCode.PAYMENT_UNAVAILABLE);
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

        Instant payUntil = now.plus(HOLD);
        long orderId =
                orders.add(buyerId, requestId, totalAmount, now, payUntil, request.fromCart());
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
        addresses.copyToOrder(orderId, delivery);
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
        payments.add(orderId, UUID.randomUUID());
        return new OrderResponse(orderId, totalAmount, now, toPay(orderId, payUntil));
    }

    private ToPay toPay(long orderId, Instant payUntil) {
        List<String> names = orders.productNames(orderId);
        String name = cut(names.getFirst());
        return new ToPay(
                payments.find(orderId).orElseThrow().tossOrderId(),
                toss.clientKey(),
                names.size() == 1 ? name : name + " 외 " + (names.size() - 1) + "건",
                payUntil);
    }

    /** 이모지는 글자 두 개로 적힌다. 그 가운데를 자르면 깨진 글자가 토스로 간다. */
    private static String cut(String name) {
        if (name.length() <= MAX_NAME) {
            return name;
        }
        boolean splits = Character.isHighSurrogate(name.charAt(MAX_NAME - 1));
        return name.substring(0, splits ? MAX_NAME - 1 : MAX_NAME);
    }

    /** 고른 상품을 고른 수만큼 취소하고, 그만큼 재고를 돌려놓는다. 하나라도 취소할 수 없으면 모두 그대로 둔다. */
    @Transactional
    MyOrderResponse cancel(long buyerId, long orderId, UUID requestId, CancelRequest request) {
        long different =
                request.items().stream().map(CancelRequest.Item::orderItemId).distinct().count();
        if (different != request.items().size()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "같은 상품은 한 번만 적을 수 있습니다.");
        }
        // 탈퇴가 환불을 살핀 뒤에 새 환불이 생기지 않게 한다. 돌려받는 길이라 시간이 지난 임시 계정도 된다.
        activeMembers.requireNotWithdrawn(buyerId);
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
                                            "이미 보냈거나 취소할 수량이 부족합니다. 주문을 다시 확인해 주세요."));
            returned.merge(optionId, item.quantity(), Integer::sum);
        }
        returned.forEach(orders::returnStock);
        payments.addRefund(cancellationId.get(), orderId, Instant.now());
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
        if (total < MIN_AMOUNT) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "카드 결제는 100원부터 할 수 있습니다.");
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

    /** 아직 결제하지 않았으면 결제창을 다시 여는 데 쓸 것. 결제가 끝났으면 {@code null}. */
    private ToPay leftToPay(SavedOrder order) {
        if (order.status() == OrderStatus.PAID) {
            return null;
        }
        // 주문을 읽은 뒤에 결제가 끝났을 수 있다. 주문의 상태가 아니라 지금 읽은 결제의 상태로 답한다.
        Payment payment = payments.find(order.orderId()).orElseThrow();
        return switch (payment.status()) {
            case PAID -> null;
            case FAILED -> throw new BusinessException(ErrorCode.PAYMENT_FAILED, payment.failure());
            // 승인을 부탁한 뒤에 창을 또 열면 두 번 결제하는 것처럼 보인다.
            case CONFIRMING -> throw new BusinessException(ErrorCode.PAYMENT_CONFIRMING);
            case READY -> {
                // 재고는 PaymentClock이 곧 푼다.
                if (payment.isOverdue(Instant.now())) {
                    throw new BusinessException(ErrorCode.PAYMENT_FAILED, PaymentService.OVERDUE);
                }
                if (!toss.isReady()) {
                    throw new BusinessException(ErrorCode.PAYMENT_UNAVAILABLE);
                }
                yield toPay(order.orderId(), payment.payUntil());
            }
        };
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
        // 받는 곳이 없는 주문(전에 산 것, 결제하지 않고 끝난 것)은 견줄 것이 없다.
        OrderRequest.Delivery sent = request.delivery();
        if (sent != null
                && addresses
                        .seenBy(order.orderId())
                        .filter(seen ->
                                seen.addressId() != sent.addressId()
                                        || seen.version() != sent.version())
                        .isPresent()) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }
        if (order.canceled()) {
            // 처음의 답을 주면 이미 취소한 주문을 '주문했어요'라고 알리게 된다.
            throw new BusinessException(ErrorCode.ORDER_CANCELED);
        }
        return new OrderResponse(
                order.orderId(), order.totalAmount(), order.orderedAt(), leftToPay(order));
    }
}
