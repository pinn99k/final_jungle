package com.tcomuse.order;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.tcomuse.global.realtime.RealtimeMessage;
import com.tcomuse.global.realtime.RealtimePublisher;
import com.tcomuse.order.OrderStore.ShownStock;
import com.tcomuse.order.StockBroadcaster.Stock;
import com.tcomuse.order.StockBroadcaster.Stocks;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;

/** 진짜 DB로는 때맞춰 만들 수 없는 순간을 본다. 한 차례를 직접 부른다. */
class StockBroadcasterTest {

    private static final long BROADCAST = 1;
    private static final long OPTION = 2;

    private final OrderStore orders = mock(OrderStore.class);
    private final RealtimePublisher publisher = mock(RealtimePublisher.class);
    private final StockBroadcaster broadcaster = new StockBroadcaster(orders, publisher);

    @Test
    @DisplayName("T-109 DB가 답하지 않아 못 보낸 재고는 다음 차례에 보낸다")
    void sendsNextTimeAfterFailure() {
        when(orders.stocksShown(Set.of(OPTION), Set.of(BROADCAST)))
                .thenThrow(new QueryTimeoutException("느림"))
                .thenReturn(left(3));
        sold();

        broadcaster.sendChanged();
        verify(publisher, times(0)).toBroadcast(any());

        broadcaster.sendChanged();
        verify(publisher).toBroadcast(news(3));
    }

    @Test
    @DisplayName("T-109 재고를 읽는 동안 팔린 것은 다음 차례에 한 번 더 보낸다")
    void soldWhileReading() {
        when(orders.stocksShown(Set.of(OPTION), Set.of(BROADCAST)))
                .thenAnswer(call -> {
                    sold();
                    return left(1);
                })
                .thenReturn(left(0));
        sold();

        broadcaster.sendChanged();
        broadcaster.sendChanged();
        broadcaster.sendChanged();

        verify(publisher).toBroadcast(news(1));
        verify(publisher).toBroadcast(news(0));
        verifyNoMoreInteractions(publisher);
        verify(orders, times(2)).stocksShown(anySet(), anySet());
    }

    @Test
    @DisplayName("T-109 팔린 것이 없으면 DB를 읽지 않는다")
    void nothingSold() {
        broadcaster.sendChanged();

        verifyNoInteractions(orders, publisher);
    }

    private void sold() {
        broadcaster.changed(new StocksChanged(Set.of(BROADCAST), List.of(OPTION)));
    }

    private static List<ShownStock> left(int stock) {
        return List.of(new ShownStock(BROADCAST, OPTION, stock));
    }

    private static RealtimeMessage news(int stock) {
        return new RealtimeMessage(
                "STOCK_CHANGED", BROADCAST, new Stocks(List.of(new Stock(OPTION, stock))));
    }
}
