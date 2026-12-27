package com.tcomuse.chat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.tcomuse.global.realtime.RealtimeMessage;
import com.tcomuse.global.realtime.RealtimePublisher;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.TaskScheduler;

/** 시계를 손으로 돌려, 언제 얼마나 묶여 가는지 본다. */
class ChatBroadcasterTest {

    private final RealtimePublisher publisher = mock(RealtimePublisher.class);
    private final TaskScheduler clock = mock(TaskScheduler.class);
    private final List<Runnable> scheduled = new ArrayList<>();
    private final ChatBroadcaster broadcaster = new ChatBroadcaster(publisher, clock);

    @BeforeEach
    void setUp() {
        when(clock.schedule(any(), any(Instant.class)))
                .thenAnswer(call -> {
                    scheduled.add(call.getArgument(0));
                    return null;
                });
    }

    @Test
    @DisplayName("T-120 조용한 방송의 첫 글은 바로 가고, 이어서 온 글은 다음 차례에 소식 하나로 간다")
    void firstAtOnceThenTogether() {
        broadcaster.add(1, chat(11));
        tick();
        verify(publisher).toBroadcast(news(1, chat(11)));

        broadcaster.add(1, chat(12));
        broadcaster.add(1, chat(13));
        verifyNoMoreInteractions(publisher);

        tick();
        verify(publisher).toBroadcast(news(1, chat(12), chat(13)));
    }

    @Test
    @DisplayName("T-120 새 글이 없으면 시계가 멈추고, 그 뒤에 온 글은 다시 바로 간다")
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
    @DisplayName("T-120 다른 방송의 글과 섞이지 않는다")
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
    @DisplayName("T-120 한 번 보내지 못해도 그 뒤의 글은 간다")
    void continuesAfterFailure() {
        doThrow(new IllegalStateException("고장")).when(publisher).toBroadcast(news(1, chat(11)));
        broadcaster.add(1, chat(11));
        tick();

        broadcaster.add(1, chat(12));
        tick();

        verify(publisher).toBroadcast(news(1, chat(12)));
    }

    /** 지금까지 예약된 일을 한 번씩 한다. */
    private void tick() {
        List<Runnable> now = List.copyOf(scheduled);
        scheduled.clear();
        now.forEach(Runnable::run);
    }

    private static ChatResponse chat(long id) {
        return new ChatResponse(id, new UUID(0, id), "지민", "글 " + id, 0);
    }

    private static RealtimeMessage news(long broadcastId, ChatResponse... chats) {
        return new RealtimeMessage(
                "CHAT_MESSAGES", broadcastId, new ChatBroadcaster.Chats(List.of(chats)));
    }
}
