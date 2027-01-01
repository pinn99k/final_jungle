package com.tcomuse.order;

import com.tcomuse.address.AddressService;
import com.tcomuse.cart.CartService;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.order.OrderStore.HeldItem;
import com.tcomuse.order.Payment.Status;
import com.tcomuse.order.PaymentStore.Refund;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 주문한 돈을 토스로 받고(R-815), 결제하지 않으면 잡아 둔 재고를 풀고(R-813), 취소하면 돌려준다.
 *
 * <p>토스를 부르기 전에 무엇을 부탁하는지 먼저 저장하고, 기다리는 동안에는 트랜잭션을 열어 두지 않는다. 답을 못 받거나 서버가 꺼져도 {@link
 * PaymentClock}이 저장한 것을 보고 다시 묻는다. DB 연결은 열 개뿐이라, 연결을 쥔 채 기다리면 몇 사람의 결제로 다른 요청이 모두 멈춘다.
 */
@Service
class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    /** 토스를 기다리는 시간({@code app.toss.read-timeout})보다 길어야, 아직 답을 기다리는 것을 겹쳐 묻지 않는다. */
    static final Duration ASK_AGAIN_AFTER = Duration.ofSeconds(65);

    /** 기다리기를 마쳤는데도 모르면 이만큼만 쉬고 다시 묻는다. 손님이 화면에서 답을 기다리고 있다. */
    private static final Duration ASK_SOON_AFTER = Duration.ofSeconds(5);

    /** 환불을 못 했을 때 다음에 부탁하기까지. 끝까지 해도 안 되면 그만두고 사람에게 맡긴다. */
    private static final List<Duration> REFUND_AGAIN_AFTER =
            List.of(
                    Duration.ofMinutes(1),
                    Duration.ofMinutes(5),
                    Duration.ofMinutes(15),
                    Duration.ofHours(1));

    static final String OVERDUE = "결제 시간이 지났습니다.";

    private final PaymentStore payments;
    private final OrderStore orders;
    private final OrderService orderService;
    private final CartService cart;
    private final AddressService addresses;
    private final TossClient toss;
    private final TransactionTemplate transaction;
    private final ApplicationEventPublisher events;

    PaymentService(
            PaymentStore payments,
            OrderStore orders,
            OrderService orderService,
            CartService cart,
            TossClient toss,
            TransactionTemplate transaction,
            ApplicationEventPublisher events,
            AddressService addresses) {
        this.payments = payments;
        this.orders = orders;
        this.orderService = orderService;
        this.cart = cart;
        this.toss = toss;
        this.transaction = transaction;
        this.events = events;
        this.addresses = addresses;
    }

    /**
     * 손님이 토스 창에서 확인을 마쳤다. 토스에 승인을 부탁하고, 승인되면 주문이 끝난다. 답을 못 들었으면 같은 것을 다시 불러 물을 수 있다.
     *
     * @param amount 토스가 화면에 알려 준 금액. 창을 열 때 바꿨으면 주문한 금액과 다르다
     */
    OrderResponse confirm(long buyerId, UUID tossOrderId, String paymentKey, int amount) {
        Payment payment = begin(buyerId, tossOrderId, paymentKey, amount);
        if (payment.status() == Status.CONFIRMING) {
            payment = settle(payment, toss.confirm(payment));
        }
        return switch (payment.status()) {
            case PAID -> orders.paidOrder(payment.orderId());
            case FAILED -> throw new BusinessException(ErrorCode.PAYMENT_FAILED, payment.failure());
            case READY, CONFIRMING -> throw new BusinessException(ErrorCode.PAYMENT_CONFIRMING);
        };
    }

    /** 이 요청이 승인을 부탁할 차례면 {@code CONFIRMING}인 결제를 준다. 앞의 요청이 이미 부탁했으면 던진다. */
    private Payment begin(long buyerId, UUID tossOrderId, String paymentKey, int amount) {
        try {
            return transaction.execute(tx -> {
                Payment payment = lock(buyerId, tossOrderId);
                if (payment.status() == Status.CONFIRMING) {
                    throw new BusinessException(ErrorCode.PAYMENT_CONFIRMING);
                }
                if (payment.status() != Status.READY) {
                    return payment;
                }
                if (payment.isOverdue(Instant.now())) {
                    fail(payment, OVERDUE);
                    return payments.find(payment.orderId()).orElseThrow();
                }
                if (payment.amount() != amount) {
                    throw new BusinessException(
                            ErrorCode.VALIDATION_ERROR, "주문한 금액과 달라 결제하지 않았습니다.");
                }
                if (!toss.isReady()) {
                    throw new BusinessException(ErrorCode.PAYMENT_UNAVAILABLE);
                }
                payments.confirming(payment.orderId(), paymentKey, Instant.now());
                return payment.confirming(paymentKey);
            });
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "다른 주문에 쓴 결제 번호입니다.");
        }
    }

    /** 손님이 결제하지 않고 창을 닫았다. 재고를 바로 푼다. 승인을 부탁한 뒤면 그만둘 수 없다. */
    void abandon(long buyerId, UUID tossOrderId) {
        transaction.executeWithoutResult(tx -> {
            Payment payment = lock(buyerId, tossOrderId);
            switch (payment.status()) {
                case READY -> fail(payment, "결제를 그만뒀습니다.");
                case CONFIRMING -> throw new BusinessException(ErrorCode.PAYMENT_CONFIRMING);
                case PAID -> throw new BusinessException(ErrorCode.INVALID_STATE, "이미 결제한 주문입니다.");
                case FAILED -> {}
            }
        });
    }

    /** 취소하고, 취소한 만큼 돌려준다. 토스가 답하지 않아도 취소는 끝났고, 환불은 {@link PaymentClock}이 이어서 한다. */
    MyOrderResponse cancel(long buyerId, long orderId, UUID requestId, CancelRequest request) {
        // 취소와 함께 내가 부탁하겠다고 적는다. 따로 적으면 그 사이에 시계나 겹쳐 온 요청이 함께 부탁한다.
        Optional<Refund> mine =
                transaction.execute(tx -> {
                    orderService.cancel(buyerId, orderId, requestId, request);
                    Instant now = Instant.now();
                    return toss.isReady()
                            ? payments.claimRefund(
                                    orderId, requestId, now, now.plus(ASK_AGAIN_AFTER))
                            : Optional.<Refund>empty();
                });
        mine.ifPresent(refund -> refund(refund, Instant.now()));
        return orderService.findMyOrder(buyerId, orderId);
    }

    /** 시간이 지나도록 결제하지 않은 주문을 끝내고 재고를 푼다. */
    void releaseOverdue(Instant now) {
        each(
                payments.overdue(now),
                orderId -> orderId,
                orderId ->
                        transaction.executeWithoutResult(tx ->
                                payments.tryLock(orderId)
                                        // 찾은 뒤에 손님이 결제를 마쳤을 수 있다.
                                        .filter(payment -> payment.status() == Status.READY)
                                        .ifPresent(payment -> fail(payment, OVERDUE))));
    }

    /** 승인을 부탁하고 답을 못 들은 결제가 어떻게 됐는지 묻는다. */
    void askUnanswered(Instant now) {
        each(
                payments.unanswered(now.minus(ASK_AGAIN_AFTER), now),
                Payment::orderId,
                payment -> {
                    Runnable askLater = () -> payments.askedAt(payment.orderId(), Instant.now());
                    Status status = settle(payment, toss.findOut(payment, askLater)).status();
                    log.info("답을 못 받은 결제를 다시 물음: orderId={}, {}", payment.orderId(), status);
                });
    }

    void refundUnanswered(Instant now) {
        each(
                payments.claimRefunds(now, now.plus(ASK_AGAIN_AFTER)),
                Refund::cancellationId,
                refund -> refund(refund, now));
    }

    private void refund(Refund refund, Instant now) {
        TossClient.RefundResult result = toss.refund(refund);
        switch (result.outcome()) {
            case DONE -> payments.refunded(refund.cancellationId(), Instant.now());
            case REFUSED -> giveUpRefund(refund, result.reason());
            case RETRY -> {
                if (refund.attempts() < REFUND_AGAIN_AFTER.size()) {
                    Duration wait = REFUND_AGAIN_AFTER.get(refund.attempts());
                    payments.retryRefund(refund.cancellationId(), now.plus(wait));
                } else {
                    giveUpRefund(refund, "여러 번 부탁해도 되지 않음: " + result.reason());
                }
            }
        }
    }

    private void giveUpRefund(Refund refund, String reason) {
        payments.refundFailed(refund.cancellationId(), reason);
        log.error("환불을 그만둔다. 사람이 봐야 한다: cancellationId={}, {}", refund.cancellationId(), reason);
    }

    /** 하나가 실패해도 나머지는 끝낸다. 실패한 것은 다음 차례에 다시 한다. */
    private static <T> void each(List<T> found, ToLongFunction<T> number, Consumer<T> work) {
        for (T one : found) {
            try {
                work.accept(one);
            } catch (RuntimeException e) {
                log.error("하나를 끝내지 못하고 다음으로 넘어감: {}", number.applyAsLong(one), e);
            }
        }
    }

    /** 토스의 답을 적는다. 모르면 {@code CONFIRMING}으로 두고 재고도 그대로 잡아 둔다. */
    private Payment settle(Payment asked, TossClient.Result result) {
        return transaction.execute(tx -> {
            Payment payment = payments.lock(asked.orderId());
            // 답을 기다리는 사이에 다른 쪽에서 먼저 물어 끝냈을 수 있다.
            if (payment.status() == Status.CONFIRMING) {
                switch (result.outcome()) {
                    case PAID -> {
                        payments.paid(payment.orderId(), Instant.now());
                        orders.paid(payment.orderId());
                    }
                    case REJECTED -> fail(payment, result.reason());
                    case UNKNOWN ->
                            payments.askedAt(
                                    payment.orderId(),
                                    Instant.now().minus(ASK_AGAIN_AFTER).plus(ASK_SOON_AFTER));
                }
            }
            return payments.find(payment.orderId()).orElseThrow();
        });
    }

    /** 결제하지 않고 끝낸다. 잡아 둔 재고와 장바구니에 있던 것을 돌려놓는다. 결제를 잠근 채로 한 번만 부른다. */
    private void fail(Payment payment, String reason) {
        payments.failed(payment.orderId(), reason);
        orders.unpaid(payment.orderId());
        addresses.dropFromOrder(payment.orderId());
        List<HeldItem> items = orders.heldItems(payment.orderId());
        // 살 때와 같은 순서(장바구니, 재고. 그 안에서는 옵션 번호)로 잠가, 사는 사람과 서로 기다리다 멈추지 않는다.
        items.stream()
                .filter(HeldItem::fromCart)
                .forEach(item ->
                        cart.putBack(
                                item.buyerId(),
                                item.optionId(),
                                item.broadcastId(),
                                item.quantity()));
        items.forEach(item -> orders.returnStock(item.optionId(), item.quantity()));
        events.publishEvent(
                new StocksChanged(
                        items.stream()
                                .map(HeldItem::broadcastId)
                                .filter(Objects::nonNull)
                                .collect(Collectors.toSet()),
                        items.stream().map(HeldItem::optionId).toList()));
    }

    private Payment lock(long buyerId, UUID tossOrderId) {
        return payments.lock(buyerId, tossOrderId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "없는 결제입니다."));
    }
}
