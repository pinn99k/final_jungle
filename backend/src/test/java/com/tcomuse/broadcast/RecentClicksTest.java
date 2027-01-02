package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.broadcast.BroadcastClickStore.Row;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@IntegrationTest
class RecentClicksTest {
    @Autowired Fixtures fixtures;
    @Autowired BroadcastClickStore store;
    @Autowired RecentClicks clicks;

    @Test
    @DisplayName("T-320-1 최근 3분 동안 같은 방송, 상품, 행동별로 다섯 브라우저부터 센다")
    void recentDistinctVisitors() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        var a = fixtures.product(1000, 10);
        var b = fixtures.product(a.companyId(), 2000, 10);
        long live = fixtures.liveBroadcast(now.minusSeconds(600), a, b).getId();
        long other = fixtures.liveBroadcast(now.minusSeconds(600), a).getId();
        var rows = new ArrayList<Row>();
        for (int i = 0; i < 4; i++) {
            UUID visitor = UUID.randomUUID();
            rows.add(click(live, a.id(), visitor, now.minusSeconds(179)));
            rows.add(click(live, a.id(), visitor, now));
        }
        rows.add(click(live, a.id(), UUID.randomUUID(), now.minusSeconds(180)));
        rows.add(click(live, a.id(), UUID.randomUUID(), now.plusSeconds(1)));
        rows.add(click(other, a.id(), UUID.randomUUID(), now));
        rows.add(click(live, b.id(), UUID.randomUUID(), now));
        rows.add(scene(live, a.id(), now));
        store.addAll(rows);
        assertThat(clicks.counts(live, now)).isEmpty();

        store.addAll(
                List.of(
                        click(live, a.id(), UUID.randomUUID(), now),
                        scene(live, a.id(), now),
                        scene(live, a.id(), now),
                        scene(live, a.id(), now),
                        scene(live, a.id(), now)));
        assertThat(clicks.counts(live, now))
                .containsExactly(
                        new ReactionCount(a.id(), "PRODUCT_CLICKED", 5),
                        new ReactionCount(a.id(), "SCENE_VIEWED", 5));
        assertThat(clicks.counts(live, now.plusSeconds(180))).isEmpty();
    }

    private Row click(long broadcast, long product, UUID visitor, Instant at) {
        return new Row(UUID.randomUUID(), broadcast, product, "PRODUCT_CLICKED", visitor, at, 0);
    }

    private Row scene(long broadcast, long product, Instant at) {
        return new Row(
                UUID.randomUUID(), broadcast, product, "SCENE_VIEWED", UUID.randomUUID(), at, 0);
    }
}
