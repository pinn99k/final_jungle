package com.tcomuse.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import com.tcomuse.global.realtime.RealtimeMessage;
import com.tcomuse.global.realtime.RealtimePublisher;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.TaskScheduler;

/** 시계를 손으로 돌려, 언제 얼마나 묶여 가는지 본다. */
class ChatBroadcasterTest {

    private final RealtimePublisher publisher = mock(RealtimePublisher.class);
    private final TaskScheduler clock = mock(TaskScheduler.class);
    private final List<Runnable> scheduled = new ArrayList<>();

    /** 마지막으로 예약한 때. */
    private Instant due;

    private final ChatBroadcaster broadcaster = new ChatBroadcaster(publisher, clock);

    @BeforeEach
    void setUp() {
        when(clock.schedule(any(), any(Instant.class)))
                .thenAnswer(call -> {
                    scheduled.add(call.getArgument(0));
                    due = call.getArgument(1);
                    return null;
                });
    }

    @Test
    @DisplayName("T-160 조용한 방송의 첫 글은 바로 가고, 이어서 온 글은 다음 차례에 소식 하나로 간다")
    void firstAtOnceThenTogether() {
        broadcaster.add(1, chat(11));
        assertDue(Duration.ZERO);
        tick();
        verify(publisher).toBroadcast(news(1, chat(11)));

        broadcaster.add(1, chat(12));
        broadcaster.add(1, chat(13));
        verifyNoMoreInteractions(publisher);
        assertDue(Duration.ofMillis(200));

        tick();
        verify(publisher).toBroadcast(news(1, chat(12), chat(13)));
    }

    @Test
    @DisplayName("T-160 새 글이 없으면 시계가 멈추고, 그 뒤에 온 글은 다시 바로 간다")
    void quietAgain() {
        broadcaster.add(1, chat(11));
        tick();
        clearInvocations(publisher);

        tick();
        tick();
        verifyNoInteractions(publisher);

        broadcaster.add(1, chat(12));
        tick();
        verify(publisher).toBroadcast(news(1, chat(12)));
    }

    @Test
    @DisplayName("T-160 다른 방송의 글과 섞이지 않는다")
    void separatedByBroadcast() {
        broadcaster.add(1, chat(11));
        broadcaster.add(2, chat(12));
        broadcaster.add(1, chat(13));

        tick();

        verify(publisher).toBroadcast(news(1, chat(11), chat(13)));
        verify(publisher).toBroadcast(news(2, chat(12)));
        verifyNoMoreInteractions(publisher);
    }

    @Test
    @DisplayName("T-160 한 번 보내지 못해도 그 뒤의 글은 간다")
    void continuesAfterFailure() {
        doThrow(new IllegalStateException("고장")).when(publisher).toBroadcast(news(1, chat(11)));
        broadcaster.add(1, chat(11));
        tick();

        broadcaster.add(1, chat(12));
        tick();

        verify(publisher).toBroadcast(news(1, chat(12)));
    }

    // 부딪히는 순간은 돌릴 때마다 다르다. 한 번만 돌리면 잠금을 빼도 통과할 때가 있다.
    @RepeatedTest(5)
    @DisplayName("T-160 여러 스레드가 한꺼번에 써도 빠지거나 두 번 가는 글이 없다")
    void nothingLostWhenCrowded() throws Exception {
        int writers = 8;
        int each = 5_000;
        // 부른 것을 모두 기억하는 보통 가짜로는 이 시험에 몇 분이 걸린다.
        var publisher = mock(RealtimePublisher.class, withSettings().stubOnly());
        var clock = mock(TaskScheduler.class, withSettings().stubOnly());
        var broadcaster = new ChatBroadcaster(publisher, clock);
        var sent = new ConcurrentLinkedQueue<Long>();
        doAnswer(
                        call -> {
                            RealtimeMessage news = call.getArgument(0);
                            ((ChatBroadcaster.Chats) news.data())
                                    .chats()
                                    .forEach(chat -> sent.add(chat.id()));
                            return null;
                        })
                .when(publisher)
                .toBroadcast(any());

        try (var pool = Executors.newFixedThreadPool(writers);
                var sender = Executors.newSingleThreadExecutor()) {
            // 0.2초를 기다리지 않고 계속 보내게 해서, 쓰는 순간과 가져가는 순간이 자주 부딪히게 한다.
            when(clock.schedule(any(), any(Instant.class)))
                    .thenAnswer(call -> {
                        sender.execute(call.getArgument(0));
                        return null;
                    });
            var work = new ArrayList<Callable<Void>>();
            for (int writer = 0; writer < writers; writer++) {
                long first = (long) writer * each;
                work.add(() -> {
                    for (int i = 0; i < each; i++) {
                        broadcaster.add(1, chat(first + i));
                    }
                    return null;
                });
            }
            for (var done : pool.invokeAll(work)) {
                done.get();
            }
            await().atMost(Duration.ofSeconds(5))
                    .untilAsserted(
                            () -> assertThat(sent).hasSizeGreaterThanOrEqualTo(writers * each));
        }

        // 순서를 가리지 않는 비교는 글이 많으면 몇십 초가 걸려서, 세워 놓고 견준다.
        assertThat(sent.stream().sorted().toList())
                .isEqualTo(LongStream.range(0, (long) writers * each).boxed().toList());
    }

    private void assertDue(Duration after) {
        assertThat(due).isCloseTo(Instant.now().plus(after), within(100, ChronoUnit.MILLIS));
    }

    /** 지금까지 예약된 일을 한 번씩 한다. */
    private void tick() {
        List<Runnable> now = List.copyOf(scheduled);
        scheduled.clear();
        now.forEach(Runnable::run);
    }

    private static ChatResponse chat(long id) {
        return new ChatResponse(id, "지민", "글 " + id, 0);
    }

    private static RealtimeMessage news(long broadcastId, ChatResponse... chats) {
        return new RealtimeMessage(
                "CHAT_MESSAGES", broadcastId, new ChatBroadcaster.Chats(List.of(chats)));
    }
}
