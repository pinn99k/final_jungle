package com.tcomuse.like;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.tcomuse.global.realtime.RealtimeMessage;
import com.tcomuse.global.realtime.RealtimePublisher;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.dao.QueryTimeoutException;

/** 진짜 DB로는 때맞춰 만들 수 없는 순간을 본다. 한 차례를 직접 부른다. */
class LikeBroadcasterTest {

    private final LikeStore likes = mock(LikeStore.class);
    private final RealtimePublisher publisher = mock(RealtimePublisher.class);
    private final LikeBroadcaster broadcaster = new LikeBroadcaster(likes, publisher);

    @Test
    @DisplayName("T-115 DB가 답하지 않아 못 보낸 수는 다음 차례에 보낸다")
    void sendsNextTimeAfterFailure() {
        when(likes.count(1)).thenThrow(new QueryTimeoutException("느림")).thenReturn(5L);
        broadcaster.changed(1);

        broadcaster.sendChanged();
        verifyNoMoreInteractions(publisher);

        broadcaster.sendChanged();
        verify(publisher).toBroadcast(count(1, 5));
    }

    @Test
    @DisplayName("T-115 세는 동안 누른 사람이 있으면 다음 차례에 한 번 더 보낸다")
    void changedWhileCounting() {
        when(likes.count(1))
                .thenAnswer(call -> {
                    broadcaster.changed(1);
                    return 1L;
                })
                .thenReturn(2L);
        broadcaster.changed(1);

        broadcaster.sendChanged();
        broadcaster.sendChanged();
        broadcaster.sendChanged();

        verify(publisher).toBroadcast(count(1, 1));
        verify(publisher).toBroadcast(count(1, 2));
        verifyNoMoreInteractions(publisher);
    }

    @Test
    @Timeout(value = 10, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    @DisplayName("T-115 DB가 멈춰도 방송마다 한 차례에 한 번만 물어본다")
    void asksOncePerTurn() {
        when(likes.count(anyLong())).thenThrow(new QueryTimeoutException("느림"));
        // 두 번호는 집합 안에서 같은 칸에 놓인다. 돌면서 다시 넣으면 서로를 끝없이 다시 만난다.
        broadcaster.changed(1);
        broadcaster.changed(17);

        broadcaster.sendChanged();

        verify(likes, times(2)).count(anyLong());
        verify(publisher, times(0)).toBroadcast(any());
    }

    private static RealtimeMessage count(long broadcastId, long count) {
        return new RealtimeMessage("LIKES_CHANGED", broadcastId, new LikeBroadcaster.Count(count));
    }
}
