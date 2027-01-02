package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.tcomuse.broadcast.BroadcastClickController.Click;
import com.tcomuse.broadcast.BroadcastClickController.Type;
import com.tcomuse.broadcast.BroadcastClickStore.Row;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.CannotCreateTransactionException;

class BroadcastClickServiceTest {

    private static final long ID = 1;
    private static final long PRODUCT = 2;

    private final BroadcastRepository broadcasts = mock(BroadcastRepository.class);
    private final BroadcastProductStore products = mock(BroadcastProductStore.class);
    private final BroadcastClickBuffer buffer = mock(BroadcastClickBuffer.class);
    private final BroadcastClickService service =
            new BroadcastClickService(broadcasts, products, buffer);

    private static final Instant START = Instant.now();

    /** START부터 지난 초. 몇 분을 기다리지 않고 시각을 정한다. */
    private final AtomicReference<Double> seconds = new AtomicReference<>(0.0);

    private final BroadcastClickService timed =
            new BroadcastClickService(broadcasts, products, buffer, new SecondsClock());

    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final CountDownLatch asked = new CountDownLatch(1);
    private final CountDownLatch answers = new CountDownLatch(1);

    @AfterEach
    void stop() {
        answers.countDown();
        executor.close();
    }

    @Test
    @DisplayName("T-278-3 끝난 지 5분이 되기 직전에 읽은 방송을 기억하고 있어도, 5분이 지나면 받지 않는다")
    void checksFiveMinutesEveryTime() {
        Instant now = Instant.now();
        Instant closes = now.plusMillis(500);
        remember(endedAt(closes.minus(Duration.ofMinutes(5))));

        click(now);

        assertThatThrownBy(() -> click(closes.plusMillis(1))).isInstanceOf(BusinessException.class);
        verify(buffer, times(1)).add(any());
        verify(broadcasts, times(1)).findById(ID);
    }

    @Test
    @DisplayName("T-278-3 5분이 지난 방송에 자꾸 보내도 DB에는 한 번만 묻는다")
    void remembersClosedBroadcast() {
        Instant now = Instant.now();
        remember(endedAt(now.minus(Duration.ofMinutes(6))));

        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> click(now)).isInstanceOf(BusinessException.class);
        }

        verify(broadcasts, times(1)).findById(ID);
    }

    @Test
    @DisplayName("T-278-9 DB가 늦게 답해도 읽은 방송을 1초 동안 기억한다")
    void keepsAfterSlowRead() {
        remember(live());
        when(broadcasts.findById(ID))
                .thenAnswer(call -> {
                    Thread.sleep(1_100);
                    return Optional.of(live());
                });

        click(Instant.now());
        click(Instant.now());

        verify(broadcasts, times(1)).findById(ID);
    }

    @Test
    @DisplayName("T-278-9 다시 읽는 동안 DB가 멈춰도, 나머지 누름은 기다리지 않고 받는다")
    void doesNotWaitForReading() throws Exception {
        remember(live());
        click(Instant.now());
        stopDatabaseThenAnswer(live());
        Instant later = Instant.now().plusSeconds(60);

        Future<?> reader = executor.submit(() -> click(later));
        assertThat(asked.await(5, TimeUnit.SECONDS)).isTrue();
        for (int i = 0; i < 5; i++) {
            executor.submit(() -> click(later)).get(5, TimeUnit.SECONDS);
        }
        answers.countDown();
        reader.get(5, TimeUnit.SECONDS);

        verify(buffer, times(7)).add(any());
        verify(broadcasts, times(2)).findById(ID);
    }

    @Test
    @DisplayName("T-278-9 다시 읽는 동안 다른 방송을 먼저 읽어도, 나머지 누름은 기다리지 않는다")
    void otherBroadcastDoesNotForgetThisOne() throws Exception {
        long other = 3;
        remember(live());
        when(broadcasts.findById(other)).thenReturn(Optional.of(live()));
        when(products.findIds(other)).thenReturn(Set.of(PRODUCT));
        click(Instant.now());
        service.add(other, newClick(), Instant.now());
        stopDatabaseThenAnswer(live());
        Instant later = Instant.now().plusSeconds(60);

        Future<?> reader = executor.submit(() -> click(later));
        assertThat(asked.await(5, TimeUnit.SECONDS)).isTrue();
        service.add(other, newClick(), later);
        executor.submit(() -> click(later)).get(5, TimeUnit.SECONDS);
        answers.countDown();
        reader.get(5, TimeUnit.SECONDS);

        verify(broadcasts, times(2)).findById(ID);
        verify(broadcasts, times(2)).findById(other);
        verify(buffer, times(5)).add(any());
    }

    @Test
    @DisplayName("T-278-9 처음 보는 방송을 읽지 못하면, 기다리던 누름도 다시 읽지 않고 함께 실패한다")
    void sharesFailure() throws Exception {
        when(broadcasts.findById(ID))
                .thenAnswer(call -> {
                    asked.countDown();
                    answers.await();
                    throw new CannotCreateTransactionException("DB가 멈췄다");
                });
        List<Future<?>> clicks = new ArrayList<>();
        clicks.add(executor.submit(() -> click(Instant.now())));
        assertThat(asked.await(5, TimeUnit.SECONDS)).isTrue();
        for (int i = 0; i < 9; i++) {
            clicks.add(executor.submit(() -> click(Instant.now())));
        }
        // 아홉 명이 모두 기다리기 시작한 뒤에 실패하게 한다.
        Thread.sleep(300);
        answers.countDown();

        for (Future<?> each : clicks) {
            assertThatThrownBy(() -> each.get(5, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(CannotCreateTransactionException.class);
        }
        verify(broadcasts, times(1)).findById(ID);

        // 실패는 기억하지 않는다.
        doReturn(Optional.of(live())).when(broadcasts).findById(ID);
        when(products.findIds(ID)).thenReturn(Set.of(PRODUCT));
        click(Instant.now());
        verify(buffer, times(1)).add(any());
    }

    @Test
    @DisplayName("T-278-9 다시 읽지 못하면 4분까지 앞에 읽은 것으로 받고, 1초에 한 번만 다시 묻는다")
    void usesKeptWhenReadingFails() throws Exception {
        remember(live());
        click(Instant.now());
        when(broadcasts.findById(ID)).thenThrow(new CannotCreateTransactionException("DB가 멈췄다"));
        Thread.sleep(1_100);

        for (int i = 0; i < 20; i++) {
            click(Instant.now());
        }
        verify(buffer, times(21)).add(any());
        verify(broadcasts, times(2)).findById(ID);

        Instant tooLate = Instant.now().plus(Duration.ofMinutes(5));
        assertThatThrownBy(() -> click(tooLate))
                .isInstanceOf(CannotCreateTransactionException.class);
        verify(buffer, times(21)).add(any());
    }

    @Test
    @DisplayName("T-278-9 차례를 얻기 직전에 앞사람이 다 읽었으면 DB에 다시 묻지 않는다")
    void doesNotReadAgainRightAfterSomeone() {
        remember(live());
        click(Instant.now());

        // 지난 기억을 본 뒤 차례를 얻기까지의 틈에 앞사람이 끝난 순간이다. 여럿을 함께 돌려서는 가끔만 생긴다.
        service.refresh(ID, Instant.now());

        verify(broadcasts, times(1)).findById(ID);
    }

    @Test
    @DisplayName("T-278-3 앞에 읽은 것은 4분 1초까지만 쓴다. 그 직전에 다시 읽지 못했어도 늘어나지 않는다")
    void failureDoesNotExtendLimit() {
        remember(live());
        clickAt(0);
        when(broadcasts.findById(ID)).thenThrow(new CannotCreateTransactionException("DB가 멈췄다"));

        clickAt(240.5);
        assertThatThrownBy(() -> clickAt(241.2))
                .isInstanceOf(CannotCreateTransactionException.class);

        verify(buffer, times(2)).add(any());
        verify(broadcasts, times(3)).findById(ID);
    }

    @Test
    @DisplayName("T-278-3 함께 기다렸어도 앞에 읽은 것을 쓸지는 누른 시각마다 따로 본다")
    void waitingClickUsesItsOwnTime() throws Exception {
        remember(live());
        clickAt(0);
        when(broadcasts.findById(ID))
                .thenAnswer(call -> {
                    asked.countDown();
                    answers.await();
                    throw new CannotCreateTransactionException("DB가 멈췄다");
                });

        Future<?> early = executor.submit(() -> clickAt(240));
        assertThat(asked.await(5, TimeUnit.SECONDS)).isTrue();
        Future<?> late = executor.submit(() -> clickAt(302));
        waitUntilWaiting(late);
        answers.countDown();

        early.get(5, TimeUnit.SECONDS);
        assertThatThrownBy(() -> late.get(5, TimeUnit.SECONDS))
                .hasCauseInstanceOf(CannotCreateTransactionException.class);
        verify(buffer, times(2)).add(any());
        verify(broadcasts, times(2)).findById(ID);
    }

    @Test
    @DisplayName("T-278-3 읽는 데 몇 분이 걸린 답은, 그사이 늦게 누른 것에 쓰지 않는다")
    void waitingClickRefusesOldAnswer() throws Exception {
        remember(live());
        stopDatabaseThenAnswer(live());

        Future<?> early = executor.submit(() -> clickAt(0));
        assertThat(asked.await(5, TimeUnit.SECONDS)).isTrue();
        Future<?> late = executor.submit(() -> clickAt(302));
        waitUntilWaiting(late);
        answers.countDown();

        early.get(5, TimeUnit.SECONDS);
        assertThatThrownBy(() -> late.get(5, TimeUnit.SECONDS))
                .cause()
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.CLICK_UNAVAILABLE));
        verify(buffer, times(1)).add(any());
    }

    @Test
    @DisplayName("T-278-3 앞에 읽은 것을 쓰는 4분은 답을 받은 때가 아니라 물은 때부터 센다")
    void countsFromAsking() {
        remember(live());
        when(broadcasts.findById(ID))
                .thenAnswer(call -> {
                    seconds.set(30.0);
                    return Optional.of(live());
                })
                .thenThrow(new CannotCreateTransactionException("DB가 멈췄다"));
        clickAt(0);

        assertThatThrownBy(() -> clickAt(250)).isInstanceOf(CannotCreateTransactionException.class);
        verify(buffer, times(1)).add(any());
    }

    @Test
    @DisplayName("T-278-3 오래전에 읽은 것으로 이미 끝난 방송의 누름을 받지 않는다")
    void doesNotUseOldReading() throws Exception {
        remember(live());
        clickAt(0);
        stopDatabaseThenAnswer(endedAt(START));

        Future<?> reader = executor.submit(() -> clickAt(3_600));
        assertThat(asked.await(5, TimeUnit.SECONDS)).isTrue();
        Future<?> next = executor.submit(() -> clickAt(3_600));
        // 앞에 읽은 것을 쓰면 기다리지 않고 바로 받는다.
        waitUntilWaiting(next);
        answers.countDown();

        for (Future<?> each : List.of(reader, next)) {
            assertThatThrownBy(() -> each.get(5, TimeUnit.SECONDS))
                    .cause()
                    .isInstanceOfSatisfying(
                            BusinessException.class,
                            e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_STATE));
        }
        verify(buffer, times(1)).add(any());
    }

    @Test
    @DisplayName("T-278-8 한도까지 찼으면 처음 보는 방송이라도 DB를 읽지 않고 거절한다")
    void refusesBeforeReadingWhenFull() {
        BroadcastClickStore store = mock(BroadcastClickStore.class);
        BroadcastClickBuffer full = new BroadcastClickBuffer(store);
        Row row =
                new Row(
                        UUID.randomUUID(),
                        ID,
                        PRODUCT,
                        "PRODUCT_CLICKED",
                        UUID.randomUUID(),
                        Instant.now(),
                        0);
        for (int i = 0; i < BroadcastClickBuffer.LIMIT; i++) {
            full.add(row);
        }
        BroadcastClickService busy = new BroadcastClickService(broadcasts, products, full);

        assertThatThrownBy(() -> busy.add(ID, newClick()))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.CLICK_UNAVAILABLE));

        verifyNoInteractions(broadcasts, products, store);
    }

    private void click(Instant now) {
        service.add(ID, newClick(), now);
    }

    private void clickAt(double second) {
        seconds.set(second);
        timed.add(ID, newClick());
    }

    /** 다른 요청의 답을 기다리기 시작할 때까지 잠깐 둔다. 기다리지 않고 끝났다면 잘못이다. */
    private static void waitUntilWaiting(Future<?> click) throws InterruptedException {
        Thread.sleep(300);
        assertThat(click).isNotDone();
    }

    private Instant instantNow() {
        return START.plusMillis(Math.round(seconds.get() * 1_000));
    }

    private class SecondsClock extends Clock {
        @Override
        public Instant instant() {
            return instantNow();
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    private static Click newClick() {
        return new Click(UUID.randomUUID(), UUID.randomUUID(), Type.PRODUCT_CLICKED, PRODUCT);
    }

    private void remember(Broadcast broadcast) {
        when(broadcasts.findById(ID)).thenReturn(Optional.of(broadcast));
        when(products.findIds(ID)).thenReturn(Set.of(PRODUCT));
    }

    private void stopDatabaseThenAnswer(Broadcast broadcast) {
        when(broadcasts.findById(ID))
                .thenAnswer(call -> {
                    asked.countDown();
                    answers.await();
                    return Optional.of(broadcast);
                });
    }

    private static Broadcast endedAt(Instant at) {
        Broadcast broadcast = live();
        broadcast.end(EndReason.HOST, at);
        return broadcast;
    }

    private static Broadcast live() {
        Instant started = Instant.now().minus(Duration.ofHours(1));
        Broadcast broadcast = new Broadcast("겨울옷", 1, 1, started, false);
        broadcast.start(started);
        return broadcast;
    }
}
