package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BroadcastClickServiceTest {

    private static final long ID = 1;
    private static final long PRODUCT = 2;

    private final BroadcastRepository broadcasts = mock(BroadcastRepository.class);
    private final BroadcastProductStore products = mock(BroadcastProductStore.class);
    private final BroadcastClickBuffer buffer = mock(BroadcastClickBuffer.class);
    private final BroadcastClickService service =
            new BroadcastClickService(broadcasts, products, buffer);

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
    @DisplayName("T-278-3 오래전에 읽은 것으로 이미 끝난 방송의 누름을 받지 않는다")
    void doesNotUseOldReading() throws Exception {
        remember(live());
        click(Instant.now());
        stopDatabaseThenAnswer(endedAt(Instant.now()));
        Instant later = Instant.now().plus(Duration.ofHours(1));

        Future<?> reader = executor.submit(() -> click(later));
        assertThat(asked.await(5, TimeUnit.SECONDS)).isTrue();
        Future<?> next = executor.submit(() -> click(later));
        // 앞에 읽은 것을 쓰면 기다리지 않고 바로 받는다.
        Thread.sleep(200);
        answers.countDown();

        assertThatThrownBy(() -> reader.get(5, TimeUnit.SECONDS))
                .hasCauseInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> next.get(5, TimeUnit.SECONDS))
                .hasCauseInstanceOf(BusinessException.class);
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
        Broadcast broadcast = new Broadcast("겨울옷", 1, 1, started);
        broadcast.start(started);
        return broadcast;
    }
}
