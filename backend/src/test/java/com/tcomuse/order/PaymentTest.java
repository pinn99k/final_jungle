package com.tcomuse.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tcomuse.address.AddressService;
import com.tcomuse.auth.ActiveMembers;
import com.tcomuse.auth.Role;
import com.tcomuse.broadcast.Broadcast;
import com.tcomuse.broadcast.BroadcastRepository;
import com.tcomuse.cart.CartService;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.FakeToss;
import com.tcomuse.support.FakeToss.Accident;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

/** 토스 대신 {@link FakeToss}가 답한다. */
@IntegrationTest
class PaymentTest {

    private static final Duration OVER = OrderService.HOLD.plusSeconds(1);

    @LocalServerPort private int port;
    @Autowired private ActiveMembers activeMembers;
    @Autowired private AddressService addresses;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private PaymentService payments;
    @Autowired private PaymentStore store;
    @Autowired private OrderStore orders;
    @Autowired private MyOrderQuery myOrders;
    @Autowired private BroadcastRepository broadcasts;
    @Autowired private CartService cart;
    @Autowired private TransactionTemplate transaction;
    @Autowired private ApplicationEventPublisher events;

    private Browser buyer;

    @BeforeEach
    void setUp() {
        buyer = Browser.as(port, fixtures.member(Role.BUYER));
    }

    @Test
    @DisplayName("T-336-1 주문하면 재고만 잡히고, 결제가 승인돼야 산 것이 된다")
    void paidOrdersOnly() {
        Product product = fixtures.product(9_700_001, 5);
        Product unsold = fixtures.product(9_700_001, 5);
        Broadcast show = fixtures.liveBroadcast(Instant.now().minusSeconds(60), product);
        UUID requestId = UUID.randomUUID();
        Map<String, Object> body = buy(show.getId(), product, 2);

        Answer placed = buyer.place(requestId, body);

        assertThat(placed.status()).isEqualTo(201);
        JsonNode payment = placed.data().path("payment");
        assertThat(payment.path("clientKey").asText()).isEqualTo(FakeToss.CLIENT_KEY);
        assertThat(payment.path("orderName").asText()).isEqualTo("시험 상품");
        assertThat(Instant.parse(payment.path("payUntil").asText()))
                .isEqualTo(
                        Instant.parse(placed.data().path("orderedAt").asText())
                                .plus(Duration.ofMinutes(10)));
        assertThat(fixtures.stock(product)).isEqualTo(3);
        long orderId = placed.data().path("orderId").asLong();
        assertThat(buyer.get("/api/orders").data().path("orders")).isEmpty();
        assertThat(buyer.get("/api/orders/" + orderId).status()).isEqualTo(404);
        assertThat(cancelOne(buyer, orderId, UUID.randomUUID()).status()).isEqualTo(404);
        assertSold(show, product, unsold, 0);
        // 답을 못 받아 다시 보내면 같은 결제를 이어서 한다.
        assertThat(buyer.place(requestId, body).data()).isEqualTo(placed.data());

        Answer paid = buyer.pay(placed, keyFor(placed));

        assertThat(paid.status()).isEqualTo(200);
        assertThat(paid.data().path("payment").isNull()).isTrue();
        assertThat(paid.data().path("totalAmount").asInt()).isEqualTo(19_400_002);
        assertThat(buyer.place(requestId, body).data()).isEqualTo(paid.data());
        assertThat(buyer.get("/api/orders").data().path("orders")).hasSize(1);
        assertSold(show, product, unsold, 1);
        assertThat(fixtures.stock(product)).isEqualTo(3);
        assertThat(paidCount(placed)).isEqualTo(1);
    }

    @Test
    @DisplayName("T-336-2 화면에서 금액을 바꾸거나 다른 결제의 번호를 보내면 산 것이 되지 않는다")
    void cannotBeForged() {
        Product product = fixtures.product(90_000, 5);
        Answer placed = buyer.place(UUID.randomUUID(), buy(null, product, 1));
        String cheap = FakeToss.authenticate(Browser.paymentId(placed), 100);

        Answer changed =
                buyer.post(
                        "/api/payments/" + Browser.paymentId(placed) + "/confirm",
                        Map.of("paymentKey", cheap, "amount", 100));

        assertThat(changed.status()).isEqualTo(400);
        assertThat(FakeToss.paidCount(Browser.paymentId(placed))).isZero();

        // 금액은 맞게 적고 100원짜리 결제를 보낸다.
        Answer sneaky = buyer.pay(placed, cheap);

        assertThat(sneaky.errorCode()).isEqualTo("PAYMENT_FAILED");
        assertThat(FakeToss.paidCount(Browser.paymentId(placed))).isZero();
        assertThat(fixtures.stock(product)).isEqualTo(5);

        // 같은 금액으로 이미 산 결제의 번호를 새 주문에 또 쓴다.
        Answer first = buyer.place(UUID.randomUUID(), buy(null, product, 1));
        String used = keyFor(first);
        buyer.pay(first, used);
        Answer second = buyer.place(UUID.randomUUID(), buy(null, product, 1));
        assertThat(buyer.pay(second, used).status()).isEqualTo(400);

        // 우리 DB에는 없고 토스에는 승인된 결제. 답을 못 받은 척해서 서버가 찾아보게 한다.
        String elsewhere = FakeToss.paidElsewhere(90_000);
        FakeToss.next(elsewhere, Accident.BROKEN);
        assertThat(buyer.pay(second, elsewhere).errorCode()).isEqualTo("PAYMENT_CONFIRMING");
        payments.askUnanswered(Instant.now().plus(PaymentService.ASK_AGAIN_AFTER));
        assertThat(buyer.pay(second, elsewhere).errorCode()).isEqualTo("PAYMENT_FAILED");
        assertThat(buyer.get("/api/orders").data().path("orders")).hasSize(1);
        assertThat(fixtures.stock(product)).isEqualTo(4);
    }

    @Test
    @DisplayName("T-336-3 카드가 거절되면 까닭을 알려 주고, 재고와 장바구니가 한 번만 돌아온다")
    void rejected() {
        Product product = fixtures.product(90_000, 5);
        Broadcast show = fixtures.liveBroadcast(Instant.now().minusSeconds(60), product);
        putInCart(product, show.getId(), 2);
        UUID requestId = UUID.randomUUID();
        Map<String, Object> body = fromCart(show.getId(), product, 2);
        Answer placed = buyer.place(requestId, body);
        assertThat(cart()).isEmpty();
        String key = keyFor(placed);
        FakeToss.next(key, Accident.REJECTED);

        Answer rejected = buyer.pay(placed, key);

        assertThat(rejected.status()).isEqualTo(409);
        assertThat(rejected.errorCode()).isEqualTo("PAYMENT_FAILED");
        String why = rejected.body().at("/error/message").asText();
        assertThat(why).contains("한도초과");
        // 다시 물어도, 같은 번호로 다시 주문해도 같은 답이고 더 돌려놓지 않는다.
        assertThat(buyer.pay(placed, key).body()).isEqualTo(rejected.body());
        assertThat(buyer.place(requestId, body).body()).isEqualTo(rejected.body());
        assertThat(fixtures.stock(product)).isEqualTo(5);
        assertThat(cart()).hasSize(1);
        assertThat(cart().get(0).path("quantity").asInt()).isEqualTo(2);
        assertThat(cart().get(0).at("/broadcast/id").asLong()).isEqualTo(show.getId());
        assertThat(paidCount(placed)).isZero();

        assertThat(buyer.order(UUID.randomUUID(), body).status()).isEqualTo(201);
        assertThat(cart()).isEmpty();
        assertThat(fixtures.stock(product)).isEqualTo(3);
    }

    @Test
    @DisplayName("T-336-20 서버의 키가 틀렸으면 결제되지 않고, 손님에게 키 이야기를 하지 않는다")
    void wrongKey() {
        Product product = fixtures.product(90_000, 5);
        Answer placed = buyer.place(UUID.randomUUID(), buy(null, product, 1));
        String key = keyFor(placed);
        FakeToss.next(key, Accident.KEY_REFUSED);

        Answer refused = buyer.pay(placed, key);

        assertThat(refused.errorCode()).isEqualTo("PAYMENT_FAILED");
        assertThat(refused.body().at("/error/message").asText()).isEqualTo("지금은 결제할 수 없습니다.");
        assertThat(fixtures.stock(product)).isEqualTo(5);
        assertThat(paidCount(placed)).isZero();
    }

    @Test
    @DisplayName("T-336-4 결제 창을 닫으면 바로 재고가 돌아오고, 그 뒤에 온 결제는 승인하지 않는다")
    void abandoned() {
        Product last = fixtures.product(120_000, 1);
        putInCart(last, null, 1);
        Answer placed = buyer.place(UUID.randomUUID(), fromCart(null, last, 1));
        Browser another = Browser.as(port, fixtures.member(Role.BUYER));
        assertThat(another.place(UUID.randomUUID(), buy(null, last, 1)).errorCode())
                .isEqualTo("OUT_OF_STOCK");
        // 그사이 다시 담았으면 나중에 담은 수량이 남는다.
        putInCart(last, null, 3);

        assertThat(buyer.abandon(placed).status()).isEqualTo(200);
        assertThat(buyer.abandon(placed).status()).isEqualTo(200);

        assertThat(fixtures.stock(last)).isEqualTo(1);
        assertThat(cart()).hasSize(1);
        assertThat(cart().get(0).path("quantity").asInt()).isEqualTo(3);
        assertThat(buyer.pay(placed, keyFor(placed)).errorCode()).isEqualTo("PAYMENT_FAILED");
        assertThat(paidCount(placed)).isZero();
        assertThat(another.order(UUID.randomUUID(), buy(null, last, 1)).status()).isEqualTo(201);
    }

    @Test
    @DisplayName("T-336-5 10분 동안 결제하지 않으면 재고가 한 번만 돌아온다")
    void overdue() {
        Product product = fixtures.product(90_000, 5);
        Answer placed = buyer.place(UUID.randomUUID(), buy(null, product, 2));

        payments.releaseOverdue(Instant.now().plus(OrderService.HOLD).minusSeconds(5));
        assertThat(fixtures.stock(product)).isEqualTo(3);

        payments.releaseOverdue(Instant.now().plus(OVER));
        payments.releaseOverdue(Instant.now().plus(OVER));

        assertThat(fixtures.stock(product)).isEqualTo(5);
        Answer late = buyer.pay(placed, keyFor(placed));
        assertThat(late.errorCode()).isEqualTo("PAYMENT_FAILED");
        assertThat(late.body().at("/error/message").asText()).contains("시간");
        assertThat(paidCount(placed)).isZero();
        assertThat(fixtures.stock(product)).isEqualTo(5);
    }

    @Test
    @DisplayName("T-336-6 승인됐는데 답이 사라지면 재고를 풀지 않고, 다시 물어 산 것으로 끝낸다")
    void answerLost() {
        Product last = fixtures.product(120_000, 1);
        UUID requestId = UUID.randomUUID();
        Answer placed = buyer.place(requestId, buy(null, last, 1));
        String key = keyFor(placed);
        FakeToss.next(key, Accident.ANSWER_LOST);

        assertThat(buyer.pay(placed, key).errorCode()).isEqualTo("PAYMENT_CONFIRMING");

        assertThat(buyer.pay(placed, key).errorCode()).isEqualTo("PAYMENT_CONFIRMING");
        assertThat(buyer.place(requestId, buy(null, last, 1)).errorCode())
                .isEqualTo("PAYMENT_CONFIRMING");
        assertThat(buyer.abandon(placed).errorCode()).isEqualTo("PAYMENT_CONFIRMING");
        payments.releaseOverdue(Instant.now().plus(OVER));
        assertThat(fixtures.stock(last)).isZero();
        // 토스가 또 답하지 못하거나 우리 키가 틀렸다고 해도 그대로 기다린다.
        for (Accident accident : List.of(Accident.BROKEN, Accident.KEY_REFUSED)) {
            FakeToss.next(key, accident);
            askAgain();
            assertThat(fixtures.stock(last)).isZero();
            assertThat(buyer.pay(placed, key).errorCode()).isEqualTo("PAYMENT_CONFIRMING");
        }

        askAgain();

        assertThat(buyer.pay(placed, key).status()).isEqualTo(200);
        assertThat(buyer.get("/api/orders").data().path("orders")).hasSize(1);
        assertThat(fixtures.stock(last)).isZero();
        assertThat(paidCount(placed)).isEqualTo(1);
    }

    @Test
    @DisplayName("T-336-7 승인 요청이 토스에 닿지 않았으면 다시 부탁해 한 번만 결제한다")
    void requestLost() {
        Product product = fixtures.product(90_000, 5);
        Answer placed = buyer.place(UUID.randomUUID(), buy(null, product, 1));
        String key = keyFor(placed);
        FakeToss.next(key, Accident.REQUEST_LOST);
        assertThat(buyer.pay(placed, key).errorCode()).isEqualTo("PAYMENT_CONFIRMING");
        assertThat(paidCount(placed)).isZero();

        askAgain();

        assertThat(buyer.pay(placed, key).status()).isEqualTo(200);
        assertThat(paidCount(placed)).isEqualTo(1);
        assertThat(fixtures.stock(product)).isEqualTo(4);
    }

    @Test
    @DisplayName("T-336-19 다시 물어 거절된 것을 안 뒤에 처음의 거절이 늦게 와도, 재고는 한 번만 돌아온다")
    void rejectedTwice() throws Exception {
        Product product = fixtures.product(90_000, 5);
        Answer placed = buyer.place(UUID.randomUUID(), buy(null, product, 1));
        String key = keyFor(placed);
        FakeToss.next(key, Accident.REJECTED_LATE);
        try (var threads = Executors.newSingleThreadExecutor()) {
            Future<Answer> waiting = threads.submit(() -> buyer.pay(placed, key));
            try {
                Instant limit = Instant.now().plusSeconds(10);
                while (!FakeToss.isRejected(key) && Instant.now().isBefore(limit)) {
                    Thread.sleep(10);
                }
                askAgain();
                assertThat(fixtures.stock(product)).isEqualTo(5);
            } finally {
                FakeToss.answerNow(key);
            }
            assertThat(waiting.get().errorCode()).isEqualTo("PAYMENT_FAILED");
        }
        assertThat(fixtures.stock(product)).isEqualTo(5);
    }

    @Test
    @DisplayName("T-336-8 창 두 개에서 같은 주문을 함께 결제하거나 결제와 그만두기가 겹쳐도, 돈과 재고가 맞는다")
    void together() throws Exception {
        Product product = fixtures.product(90_000, 100);
        int paid = 0;
        try (var threads = Executors.newFixedThreadPool(3)) {
            for (int i = 0; i < 20; i++) {
                Answer placed = buyer.place(UUID.randomUUID(), buy(null, product, 1));
                String one = keyFor(placed);
                String two = keyFor(placed);
                List<Callable<Answer>> taps =
                        List.of(
                                () -> buyer.pay(placed, one),
                                () -> buyer.pay(placed, two),
                                () -> buyer.abandon(placed));
                for (Future<Answer> tap : threads.invokeAll(taps.subList(0, i % 2 == 0 ? 2 : 3))) {
                    assertThat(tap.get().status()).isLessThan(500);
                }

                boolean isPaid = buyer.pay(placed, one).status() == 200;

                assertThat(paidCount(placed)).isEqualTo(isPaid ? 1 : 0);
                paid += isPaid ? 1 : 0;
                assertThat(fixtures.stock(product)).isEqualTo(100 - paid);
            }
        }
        assertThat(paid).isGreaterThanOrEqualTo(10);
    }

    @Test
    @DisplayName("T-336-9 나눠 취소하면 취소한 만큼씩 한 번만 돌려준다")
    void refunds() {
        Product product = fixtures.product(90_000, 5);
        Answer placed = buyer.place(UUID.randomUUID(), buy(null, product, 3));
        String key = keyFor(placed);
        buyer.pay(placed, key);
        long orderId = placed.data().path("orderId").asLong();
        UUID once = UUID.randomUUID();

        JsonNode order = cancelOne(buyer, orderId, once).data();

        assertThat(order.path("canceledAmount").asInt()).isEqualTo(90_000);
        assertThat(order.path("refundingAmount").asInt()).isZero();
        assertThat(FakeToss.refunds(key)).containsExactly(90_000);
        assertThat(cancelOne(buyer, orderId, once).data()).isEqualTo(order);
        assertThat(FakeToss.refunds(key)).containsExactly(90_000);

        buyer.cancelAll(orderId);

        assertThat(FakeToss.refunds(key)).containsExactly(90_000, 180_000);
        assertThat(fixtures.stock(product)).isEqualTo(5);
    }

    @Test
    @DisplayName("T-336-10 환불의 답을 못 받아도 취소는 끝나고, 다시 부탁해 한 번만 돌려준다")
    void refundLater() {
        Product product = fixtures.product(90_000, 5);
        for (Accident accident :
                List.of(Accident.ANSWER_LOST, Accident.REQUEST_LOST, Accident.BROKEN)) {
            Answer placed = buyer.place(UUID.randomUUID(), buy(null, product, 2));
            String key = keyFor(placed);
            buyer.pay(placed, key);
            long orderId = placed.data().path("orderId").asLong();
            FakeToss.next(key, accident);

            JsonNode order = cancelOne(buyer, orderId, UUID.randomUUID()).data();

            assertThat(order.path("canceledAmount").asInt()).isEqualTo(90_000);
            assertThat(order.path("refundingAmount").asInt()).isEqualTo(90_000);
            assertThat(fixtures.stock(product)).isEqualTo(4);

            payments.refundUnanswered(Instant.now().plus(PaymentService.ASK_AGAIN_AFTER));

            JsonNode later = buyer.get("/api/orders/" + orderId).data();
            assertThat(later.path("refundingAmount").asInt()).isZero();
            assertThat(FakeToss.refunds(key)).as("%s", accident).containsExactly(90_000);
            buyer.cancelAll(orderId);
        }
    }

    @Test
    @DisplayName("T-336-11 남의 결제는 승인하거나 그만둘 수 없고, 소비자가 아니면 막힌다")
    void othersPayment() {
        Product product = fixtures.product(90_000, 5);
        Answer placed = buyer.place(UUID.randomUUID(), buy(null, product, 1));
        Browser another = Browser.as(port, fixtures.member(Role.BUYER));

        assertThat(another.pay(placed, keyFor(placed)).status()).isEqualTo(404);
        assertThat(another.abandon(placed).status()).isEqualTo(404);
        assertThat(Browser.as(port, fixtures.member(Role.COMPANY)).abandon(placed).status())
                .isEqualTo(403);
        assertThat(Browser.visit(port).abandon(placed).status()).isEqualTo(401);

        assertThat(fixtures.stock(product)).isEqualTo(4);
        assertThat(paidCount(placed)).isZero();
        assertThat(buyer.pay(placed, keyFor(placed)).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("T-336-12 결제가 생기기 전에 산 것도 그대로 보이고, 취소하면 토스를 부르지 않는다")
    void orderedBefore() {
        Product product = fixtures.product(90_000, 5);
        long buyerId = fixtures.member(Role.BUYER);
        long orderId =
                jdbc.sql(
                                """
                                WITH o AS (
                                    INSERT INTO orders (buyer_id, request_id, total_amount, ordered_at)
                                    VALUES (:buyer, gen_random_uuid(), 90000, now()) RETURNING id
                                ), i AS (
                                    INSERT INTO order_items
                                        (order_id, option_id, product_name, unit_price, quantity)
                                    SELECT id, :option, '시험 상품', 90000, 1 FROM o
                                )
                                SELECT id FROM o
                                """)
                        .param("buyer", buyerId)
                        .param("option", product.optionId())
                        .query(Long.class)
                        .single();

        JsonNode canceled = cancelOne(Browser.as(port, buyerId), orderId, UUID.randomUUID()).data();

        assertThat(canceled.path("canceledAmount").asInt()).isEqualTo(90_000);
        assertThat(canceled.path("refundingAmount").asInt()).isZero();
        assertThat(fixtures.stock(product)).isEqualTo(6);
    }

    @Test
    @DisplayName("T-336-24 결제를 기다리던 중에 키가 빠지면 결제도 환불도 부탁하지 않고, 취소만 끝낸다")
    void keyRemoved() {
        Product product = fixtures.product(90_000, 5);
        long buyerId = fixtures.member(Role.BUYER);
        Browser someone = Browser.as(port, buyerId);
        TossClient noToss =
                new TossClient(
                        new TossProperties(
                                "live_ck_1", "live_sk_1", FakeToss.url(), Duration.ofSeconds(1)),
                        new ObjectMapper());
        OrderService orderService =
                new OrderService(
                        orders,
                        store,
                        noToss,
                        myOrders,
                        broadcasts,
                        cart,
                        events,
                        activeMembers,
                        addresses);
        PaymentService withoutKey =
                new PaymentService(
                        store, orders, orderService, cart, noToss, transaction, events, addresses);
        UUID requestId = UUID.randomUUID();
        Answer waiting = someone.place(requestId, buy(null, product, 1));
        String key = keyFor(waiting);

        OrderRequest again =
                new OrderRequest(
                        false,
                        new OrderRequest.Delivery(
                                (Long) someone.delivery().get("addressId"),
                                (Integer) someone.delivery().get("version")),
                        List.of(new OrderRequest.Item(product.optionId(), null, 1, 90_000)));
        assertThatThrownBy(() ->
                        transaction.execute(tx -> orderService.create(buyerId, requestId, again)))
                .isInstanceOfSatisfying(BusinessException.class, PaymentTest::isUnavailable);
        assertThatThrownBy(() ->
                        withoutKey.confirm(
                                buyerId, UUID.fromString(Browser.paymentId(waiting)), key, 90_000))
                .isInstanceOfSatisfying(BusinessException.class, PaymentTest::isUnavailable);
        assertThat(paidCount(waiting)).isZero();

        // 키가 돌아오면 이어서 결제한다.
        assertThat(someone.pay(waiting, key).status()).isEqualTo(200);
        long orderId = waiting.data().path("orderId").asLong();
        long itemId = someone.get("/api/orders/" + orderId).data().at("/items/0/id").asLong();

        MyOrderResponse canceled =
                withoutKey.cancel(
                        buyerId,
                        orderId,
                        UUID.randomUUID(),
                        new CancelRequest(List.of(new CancelRequest.Item(itemId, 1))));

        assertThat(canceled.canceledAmount()).isEqualTo(90_000);
        assertThat(canceled.refundingAmount()).isEqualTo(90_000);
        assertThat(fixtures.stock(product)).isEqualTo(5);

        payments.refundUnanswered(Instant.now());

        assertThat(FakeToss.refunds(key)).containsExactly(90_000);
    }

    @Test
    @DisplayName("T-336-25 토스가 바로 실패라고 답했으면 몇 초 뒤에 다시 물어 끝낸다")
    void askSoon() {
        Product product = fixtures.product(90_000, 5);
        Answer placed = buyer.place(UUID.randomUUID(), buy(null, product, 1));
        String key = keyFor(placed);
        FakeToss.next(key, Accident.BROKEN);
        assertThat(buyer.pay(placed, key).errorCode()).isEqualTo("PAYMENT_CONFIRMING");

        payments.askUnanswered(Instant.now().plusSeconds(6));

        assertThat(buyer.pay(placed, key).status()).isEqualTo(200);
        assertThat(paidCount(placed)).isEqualTo(1);
    }

    @Test
    @DisplayName("T-336-26 이미 돌려준 것을 또 부탁해 거절되면, 토스에서 찾아보고 돌려준 것으로 적는다")
    void alreadyRefunded() {
        Product product = fixtures.product(90_000, 5);
        Paid all = paid(product, 1);
        FakeToss.refundElsewhere(all.key(), 90_000);
        assertThat(refunding(cancelOne(buyer, all.orderId(), UUID.randomUUID()).data())).isZero();
        assertThat(FakeToss.refunds(all.key())).containsExactly(90_000);

        Paid some = paid(product, 2);
        FakeToss.refundElsewhere(some.key(), 90_000);
        FakeToss.refuse(some.key(), 403, "NOT_CANCELABLE_AMOUNT", "취소 할 수 없는 금액 입니다.");
        assertThat(refunding(cancelOne(buyer, some.orderId(), UUID.randomUUID()).data())).isZero();
        assertThat(FakeToss.refunds(some.key())).containsExactly(90_000);
    }

    @Test
    @DisplayName("T-336-26 돌려줄 수 없다는 환불은 더 부탁하지 않고, 돌려주지 못한 돈으로 남긴다")
    void refundRefused() {
        Paid paid = paid(fixtures.product(90_000, 5), 1);
        FakeToss.refuse(paid.key(), 404, "NOT_FOUND_PAYMENT", "존재하지 않는 결제 정보 입니다.");

        cancelOne(buyer, paid.orderId(), UUID.randomUUID());
        payments.refundUnanswered(Instant.now().plus(Duration.ofDays(1)));

        assertThat(FakeToss.cancelRequests(paid.key())).isEqualTo(1);
        assertThat(FakeToss.refunds(paid.key())).isEmpty();
        assertThat(refunding(buyer.get("/api/orders/" + paid.orderId()).data())).isEqualTo(90_000);
        assertThat(refundFailure(paid.orderId())).hasValue("404 NOT_FOUND_PAYMENT");
    }

    @Test
    @DisplayName("T-336-26 환불이 거듭 실패하면 점점 뜸하게 다섯 번까지만 부탁한다")
    void refundBacksOff() {
        Paid paid = paid(fixtures.product(90_000, 5), 1);
        FakeToss.next(paid.key(), Accident.BROKEN);
        cancelOne(buyer, paid.orderId(), UUID.randomUUID());
        Instant now = Instant.now();
        int asked = 1;
        for (int minutes : List.of(1, 5, 15, 60)) {
            payments.refundUnanswered(now.plus(Duration.ofMinutes(minutes)).minusSeconds(10));
            assertThat(FakeToss.cancelRequests(paid.key())).isEqualTo(asked);
            assertThat(refundFailure(paid.orderId())).isEmpty();

            now = now.plus(Duration.ofMinutes(minutes));
            FakeToss.next(paid.key(), Accident.BROKEN);
            payments.refundUnanswered(now);
            assertThat(FakeToss.cancelRequests(paid.key())).isEqualTo(++asked);
        }

        payments.refundUnanswered(now.plus(Duration.ofDays(1)));

        assertThat(FakeToss.cancelRequests(paid.key())).isEqualTo(5);
        assertThat(refundFailure(paid.orderId())).isNotEmpty();
        assertThat(refunding(buyer.get("/api/orders/" + paid.orderId()).data())).isEqualTo(90_000);
    }

    @Test
    @DisplayName("T-336-27 환불의 답을 기다리는 사이에 같은 취소가 또 와도 토스에는 한 번만 부탁한다")
    void refundOnce() throws Exception {
        Paid paid = paid(fixtures.product(90_000, 5), 1);
        UUID once = UUID.randomUUID();
        FakeToss.next(paid.key(), Accident.ANSWER_LATE);
        try (var threads = Executors.newSingleThreadExecutor()) {
            Future<Answer> first = threads.submit(() -> cancelOne(buyer, paid.orderId(), once));
            try {
                Instant limit = Instant.now().plusSeconds(10);
                while (FakeToss.cancelRequests(paid.key()) == 0 && Instant.now().isBefore(limit)) {
                    Thread.sleep(10);
                }

                Answer second = cancelOne(buyer, paid.orderId(), once);
                payments.refundUnanswered(Instant.now());

                assertThat(second.status()).isEqualTo(200);
                assertThat(refunding(second.data())).isEqualTo(90_000);
                assertThat(FakeToss.cancelRequests(paid.key())).isEqualTo(1);
            } finally {
                FakeToss.answerNow(paid.key());
            }
            assertThat(first.get().status()).isEqualTo(200);
            assertThat(refunding(first.get().data())).isZero();
        }
        assertThat(FakeToss.cancelRequests(paid.key())).isEqualTo(1);
    }

    @Test
    @DisplayName("T-336-28 화면을 고쳐 가상계좌로 결제하면 계좌를 없앤 뒤에 거절하고, 재고와 장바구니를 돌려놓는다")
    void depositRefused() {
        Product product = fixtures.product(90_000, 5);
        putInCart(product, null, 1);
        Answer placed = buyer.place(UUID.randomUUID(), fromCart(null, product, 1));
        String key = FakeToss.authenticateDeposit(Browser.paymentId(placed), 90_000);

        Answer refused = buyer.pay(placed, key);

        assertThat(refused.errorCode()).isEqualTo("PAYMENT_FAILED");
        assertThat(message(refused)).isEqualTo("카드와 간편결제만 이용할 수 있습니다.");
        assertThat(FakeToss.status(key)).isEqualTo("CANCELED");
        assertThat(fixtures.stock(product)).isEqualTo(5);
        assertThat(cart()).hasSize(1);

        // 계좌를 없애지 못했으면 돈이 들어올 수 있다. 없앨 때까지 끝내지 않는다.
        Answer next = buyer.place(UUID.randomUUID(), fromCart(null, product, 1));
        String open = FakeToss.authenticateDeposit(Browser.paymentId(next), 90_000);
        FakeToss.next(open, Accident.CANCEL_BROKEN);
        assertThat(buyer.pay(next, open).errorCode()).isEqualTo("PAYMENT_CONFIRMING");
        assertThat(FakeToss.status(open)).isEqualTo("WAITING_FOR_DEPOSIT");
        assertThat(fixtures.stock(product)).isEqualTo(4);

        askAgain();

        assertThat(buyer.pay(next, open).errorCode()).isEqualTo("PAYMENT_FAILED");
        assertThat(FakeToss.status(open)).isEqualTo("CANCELED");
        assertThat(fixtures.stock(product)).isEqualTo(5);
        assertThat(cart()).hasSize(1);
    }

    @Test
    @DisplayName("T-336-28 가상계좌를 없애지 못한 사이에 돈이 들어오면, 돌려준 것을 볼 때까지 사지도 풀지도 않는다")
    void depositedBeforeRefused() {
        Product product = fixtures.product(90_000, 5);
        putInCart(product, null, 1);
        Answer placed = buyer.place(UUID.randomUUID(), fromCart(null, product, 1));
        String key = FakeToss.authenticateDeposit(Browser.paymentId(placed), 90_000);
        FakeToss.next(key, Accident.CANCEL_BROKEN);
        assertThat(buyer.pay(placed, key).errorCode()).isEqualTo("PAYMENT_CONFIRMING");
        FakeToss.deposit(key);

        // 돌려받을 계좌를 몰라 우리가 취소할 수 없다.
        for (int i = 0; i < 2; i++) {
            askAgain();

            assertThat(buyer.pay(placed, key).errorCode()).isEqualTo("PAYMENT_CONFIRMING");
            assertThat(buyer.get("/api/orders/" + orderId(placed)).status()).isEqualTo(404);
            assertThat(fixtures.stock(product)).isEqualTo(4);
            assertThat(cart()).isEmpty();
        }

        FakeToss.refundElsewhere(key, 90_000);
        askAgain();

        assertThat(buyer.pay(placed, key).errorCode()).isEqualTo("PAYMENT_FAILED");
        assertThat(fixtures.stock(product)).isEqualTo(5);
        assertThat(cart()).hasSize(1);
    }

    @ParameterizedTest
    @DisplayName("T-336-28 화면을 고쳐 받지 않는 수단으로 승인되면, 돌려준 뒤에 거절한다")
    @ValueSource(strings = {"계좌이체", "휴대폰", "문화상품권"})
    void otherMethodsRefunded(String method) {
        Product product = fixtures.product(90_000, 5);
        Answer placed = buyer.place(UUID.randomUUID(), buy(null, product, 1));
        String key = FakeToss.authenticateWith(method, Browser.paymentId(placed), 90_000);

        Answer refused = buyer.pay(placed, key);

        assertThat(refused.errorCode()).isEqualTo("PAYMENT_FAILED");
        assertThat(message(refused)).isEqualTo("카드와 간편결제만 이용할 수 있습니다.");
        assertThat(FakeToss.refunds(key)).containsExactly(90_000);
        assertThat(fixtures.stock(product)).isEqualTo(5);

        Answer next = buyer.place(UUID.randomUUID(), buy(null, product, 1));
        String held = FakeToss.authenticateWith(method, Browser.paymentId(next), 90_000);
        FakeToss.next(held, Accident.CANCEL_BROKEN);
        assertThat(buyer.pay(next, held).errorCode()).isEqualTo("PAYMENT_CONFIRMING");
        assertThat(FakeToss.refunds(held)).isEmpty();
        assertThat(fixtures.stock(product)).isEqualTo(4);

        askAgain();

        assertThat(buyer.pay(next, held).errorCode()).isEqualTo("PAYMENT_FAILED");
        assertThat(FakeToss.refunds(held)).containsExactly(90_000);
        assertThat(fixtures.stock(product)).isEqualTo(5);
    }

    @Test
    @DisplayName("T-336-28 카드 창에서 고른 간편결제는 산 것이 된다")
    void easyPayAccepted() {
        Product product = fixtures.product(90_000, 5);
        Answer placed = buyer.place(UUID.randomUUID(), buy(null, product, 1));
        String key = FakeToss.authenticateWith("간편결제", Browser.paymentId(placed), 90_000);

        assertThat(buyer.pay(placed, key).status()).isEqualTo(200);
        assertThat(FakeToss.refunds(key)).isEmpty();
        assertThat(fixtures.stock(product)).isEqualTo(4);
    }

    @Test
    @DisplayName("T-336-29 토스의 일시적인 오류로는 결제를 끝내지 않고, 다시 물어 끝낸다")
    void temporaryErrors() {
        Product product = fixtures.product(90_000, 5);
        int stock = 5;
        for (var error :
                Map.of(
                                "REQUEST_TIMEOUT", 408,
                                "PROVIDER_ERROR", 400,
                                "FORBIDDEN_CONSECUTIVE_REQUEST", 403)
                        .entrySet()) {
            Answer placed = buyer.place(UUID.randomUUID(), buy(null, product, 1));
            String key = keyFor(placed);
            FakeToss.refuse(key, error.getValue(), error.getKey(), "잠시 후 다시 시도해주세요.");

            assertThat(buyer.pay(placed, key).errorCode())
                    .as(error.getKey())
                    .isEqualTo("PAYMENT_CONFIRMING");
            assertThat(fixtures.stock(product)).isEqualTo(--stock);

            askAgain();

            assertThat(buyer.pay(placed, key).status()).isEqualTo(200);
            assertThat(paidCount(placed)).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("T-336-29 토스가 까닭을 비워 보내도 알아들을 말로 알리고, 주소를 바꾸는 결제 번호는 받지 않는다")
    void strangeValues() {
        Product product = fixtures.product(90_000, 5);
        Answer placed = buyer.place(UUID.randomUUID(), buy(null, product, 1));
        String key = keyFor(placed);
        FakeToss.refuse(key, 403, "REJECT_CARD_PAYMENT", null);

        assertThat(message(buyer.pay(placed, key))).isEqualTo("결제가 승인되지 않았습니다.");

        Answer next = buyer.place(UUID.randomUUID(), buy(null, product, 1));
        for (String forged : List.of("../abc", "a/b", "a?b", "a%2Fb", "a b", "..")) {
            assertThat(buyer.pay(next, forged).errorCode())
                    .as(forged)
                    .isEqualTo("VALIDATION_ERROR");
        }
        assertThat(buyer.pay(next, keyFor(next)).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("T-336-30 10분이 지났으면 재고를 풀기 전이어도 결제하지 않는다")
    void overdueAtOnce() {
        Product product = fixtures.product(90_000, 5);
        UUID requestId = UUID.randomUUID();
        Answer placed = buyer.place(requestId, buy(null, product, 1));
        jdbc.sql("UPDATE orders SET pay_until = now() - interval '1 second' WHERE id = :id")
                .param("id", orderId(placed))
                .update();

        Answer again = buyer.place(requestId, buy(null, product, 1));
        Answer late = buyer.pay(placed, keyFor(placed));

        for (Answer answer : List.of(again, late)) {
            assertThat(answer.errorCode()).isEqualTo("PAYMENT_FAILED");
            assertThat(message(answer)).contains("시간");
        }
        assertThat(paidCount(placed)).isZero();
        assertThat(fixtures.stock(product)).isEqualTo(5);
        payments.releaseOverdue(Instant.now());
        assertThat(fixtures.stock(product)).isEqualTo(5);
    }

    @Test
    @DisplayName("T-336-30 주문을 읽은 뒤에 결제가 끝나도, 기다리라고 하지 않고 끝난 대로 답한다")
    void finishedMeanwhile() {
        Product product = fixtures.product(90_000, 5);
        UUID bought = UUID.randomUUID();
        Answer paid = buyer.place(bought, buy(null, product, 1));
        buyer.pay(paid, keyFor(paid));
        UUID left = UUID.randomUUID();
        Answer abandoned = buyer.place(left, buy(null, product, 1));
        buyer.abandon(abandoned);

        // 주문은 끝나기 전의 것을, 결제는 끝난 뒤의 것을 읽은 순간을 만든다.
        setOrderStatus(paid, "PENDING");
        setOrderStatus(abandoned, "PENDING");
        try {
            Answer first = buyer.place(bought, buy(null, product, 1));
            assertThat(first.status()).isLessThan(300);
            assertThat(first.data().path("payment").isNull()).isTrue();
            assertThat(buyer.place(left, buy(null, product, 1)).errorCode())
                    .isEqualTo("PAYMENT_FAILED");
        } finally {
            setOrderStatus(paid, "PAID");
            setOrderStatus(abandoned, "UNPAID");
        }
    }

    @Test
    @DisplayName("T-336-31 끝내지 못하는 주문이 하나 있어도 나머지는 끝난다")
    void oneFails() {
        Product broken = fixtures.product(90_000, 5);
        Product fine = fixtures.product(90_000, 5);
        buyer.place(UUID.randomUUID(), buy(null, broken, 1));
        buyer.place(UUID.randomUUID(), buy(null, fine, 1));
        cannotReturn(broken);

        payments.releaseOverdue(Instant.now().plus(OVER));

        assertThat(fixtures.stock(fine)).isEqualTo(5);
        setStock(broken, 4);
        payments.releaseOverdue(Instant.now().plus(OVER));
        assertThat(fixtures.stock(broken)).isEqualTo(5);

        for (Product product : List.of(broken, fine)) {
            Answer placed = buyer.place(UUID.randomUUID(), buy(null, product, 1));
            String key = keyFor(placed);
            FakeToss.next(key, Accident.BROKEN);
            buyer.pay(placed, key);
            FakeToss.expire(key);
        }
        cannotReturn(broken);

        askAgain();

        assertThat(fixtures.stock(fine)).isEqualTo(5);
        setStock(broken, 4);
        askAgain();
        assertThat(fixtures.stock(broken)).isEqualTo(5);
    }

    @Test
    @DisplayName("T-336-32 결제하지 않은 것이 돌아와 장바구니가 20가지를 넘어도, 담겨 있는 것은 다시 담을 수 있다")
    void overfullCart() {
        List<Product> first = products(15);
        first.forEach(product -> putInCart(product, null, 1));
        List<Map<String, Object>> items =
                first.stream().map(product -> itemOf(null, product, 1)).toList();
        Answer placed = buyer.place(UUID.randomUUID(), Map.of("items", items, "fromCart", true));
        products(10).forEach(product -> putInCart(product, null, 1));

        buyer.abandon(placed);

        assertThat(cart()).hasSize(25);
        putInCart(first.getFirst(), null, 1);
        assertThat(cart()).hasSize(25);
        Map<String, Object> another = itemOf(null, fixtures.product(90_000, 5), 1);
        assertThat(buyer.post("/api/cart", another).errorCode()).isEqualTo("CART_FULL");
        assertThat(cart()).hasSize(25);
    }

    @Test
    @DisplayName("T-336-32 긴 상품 이름을 이모지 가운데에서 자르지 않고, 100원보다 적은 주문은 받지 않는다")
    void whatTossAccepts() {
        Product product = fixtures.product(90_000, 5);
        jdbc.sql("UPDATE products SET name = :name WHERE id = :id")
                .param("name", "가".repeat(89) + "🧥" + "나".repeat(5))
                .param("id", product.id())
                .update();
        Answer placed = buyer.place(UUID.randomUUID(), buy(null, product, 1));
        assertThat(placed.data().at("/payment/orderName").asText()).isEqualTo("가".repeat(89));

        Product cheap = fixtures.product(99, 5);
        Answer refused = buyer.place(UUID.randomUUID(), buy(null, cheap, 1));
        assertThat(refused.errorCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(message(refused)).contains("100원");
        assertThat(fixtures.stock(cheap)).isEqualTo(5);
        assertThat(buyer.place(UUID.randomUUID(), buy(null, cheap, 2)).status()).isEqualTo(201);
    }

    private record Paid(long orderId, String key) {}

    private Paid paid(Product product, int quantity) {
        Answer placed = buyer.place(UUID.randomUUID(), buy(null, product, quantity));
        String key = keyFor(placed);
        assertThat(buyer.pay(placed, key).status()).isEqualTo(200);
        return new Paid(orderId(placed), key);
    }

    private static long orderId(Answer placed) {
        return placed.data().path("orderId").asLong();
    }

    private static int refunding(JsonNode order) {
        return order.path("refundingAmount").asInt(-1);
    }

    private static String message(Answer answer) {
        return answer.body().at("/error/message").asText();
    }

    private static void isUnavailable(BusinessException e) {
        assertThat(e.errorCode()).isEqualTo(ErrorCode.PAYMENT_UNAVAILABLE);
    }

    private Optional<String> refundFailure(long orderId) {
        return jdbc.sql(
                        """
                        SELECT failure FROM refunds WHERE order_id = :id AND failure IS NOT NULL
                        """)
                .param("id", orderId)
                .query(String.class)
                .optional();
    }

    private void setOrderStatus(Answer placed, String status) {
        jdbc.sql("UPDATE orders SET status = :status WHERE id = :id")
                .param("status", status)
                .param("id", orderId(placed))
                .update();
    }

    /** 하나라도 돌려놓으면 칸에 담을 수 있는 수를 넘어, 이 상품의 재고를 푸는 일이 실패한다. */
    private void cannotReturn(Product product) {
        setStock(product, Integer.MAX_VALUE);
    }

    private void setStock(Product product, int stock) {
        jdbc.sql("UPDATE product_options SET stock = :stock WHERE id = :id")
                .param("stock", stock)
                .param("id", product.optionId())
                .update();
    }

    private List<Product> products(int count) {
        return Stream.generate(() -> fixtures.product(90_000, 5)).limit(count).toList();
    }

    /** 방송 중 성과와 인기 상품에 나오는지. 리포트와 성과 비교는 BroadcastComparisonTest가 본다. */
    private void assertSold(Broadcast show, Product product, Product unsold, int orders) {
        JsonNode live =
                Browser.as(port, product.companyId())
                        .get("/api/broadcasts/" + show.getId() + "/live-metrics")
                        .data();
        assertThat(live.path("orderCount").asInt(-1)).isEqualTo(orders);
        assertThat(live.path("salesAmount").asInt(-1)).isEqualTo(orders * 2 * product.price());
        // 산 사람이 없으면 나중에 올린 것이 먼저다.
        JsonNode popular =
                buyer.get("/api/products?sort=POPULAR&minPrice=9700000&maxPrice=9700009").data();
        assertThat(popular.at("/products/0/id").asLong())
                .isEqualTo(orders == 0 ? unsold.id() : product.id());
    }

    private static String keyFor(Answer placed) {
        return FakeToss.authenticate(
                Browser.paymentId(placed), placed.data().path("totalAmount").asInt());
    }

    private static long paidCount(Answer placed) {
        return FakeToss.paidCount(Browser.paymentId(placed));
    }

    private void askAgain() {
        payments.askUnanswered(Instant.now().plus(PaymentService.ASK_AGAIN_AFTER));
        // 다음에 물을 수 있게 물은 때를 되돌린다.
        jdbc.sql("UPDATE payments SET asked_at = now() WHERE status = 'CONFIRMING'").update();
    }

    private static Answer cancelOne(Browser browser, long orderId, UUID requestId) {
        JsonNode item = browser.get("/api/orders/" + orderId).data().at("/items/0");
        return browser.post(
                requestId,
                "/api/orders/" + orderId + "/cancel",
                Map.of(
                        "items",
                        List.of(Map.of("orderItemId", item.path("id").asLong(), "quantity", 1))));
    }

    private void putInCart(Product product, Long broadcastId, int quantity) {
        Map<String, Object> item = new HashMap<>();
        item.put("optionId", product.optionId());
        item.put("broadcastId", broadcastId);
        item.put("quantity", quantity);
        assertThat(buyer.post("/api/cart", item).status()).isLessThan(300);
    }

    private JsonNode cart() {
        return buyer.get("/api/cart").data().path("items");
    }

    private static Map<String, Object> fromCart(Long broadcastId, Product product, int quantity) {
        Map<String, Object> body = new HashMap<>(buy(broadcastId, product, quantity));
        body.put("fromCart", true);
        return body;
    }

    private static Map<String, Object> buy(Long broadcastId, Product product, int quantity) {
        return Map.of("items", List.of(itemOf(broadcastId, product, quantity)));
    }

    private static Map<String, Object> itemOf(Long broadcastId, Product product, int quantity) {
        Map<String, Object> item = new HashMap<>();
        item.put("optionId", product.optionId());
        item.put("broadcastId", broadcastId);
        item.put("quantity", quantity);
        item.put("unitPrice", product.price());
        return item;
    }
}
