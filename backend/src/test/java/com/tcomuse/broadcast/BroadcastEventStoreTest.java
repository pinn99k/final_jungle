package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class BroadcastEventStoreTest {

    private static final Instant START = Instant.parse("2026-12-26T11:00:00Z");

    @Autowired private BroadcastEventStore events;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;

    record Row(String type, long offsetMs) {}

    @Test
    @DisplayName("T-05 종료 시각이 없으면 방송을 끝난 상태로 저장할 수 없다")
    void rejectsMissingEndTime() {
        Broadcast broadcast = fixtures.liveBroadcast(START);

        assertThatThrownBy(() ->
                        jdbc.sql(
                                        """
                                        UPDATE broadcasts SET status = 'ENDED', end_reason = 'HOST'
                                        WHERE id = :id
                                        """)
                                .param("id", broadcast.getId())
                                .update())
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_broadcasts_state");
    }

    @Test
    @DisplayName("T-05 시험 방송은 방송을 연 기업의 상품을 소개한다")
    void usesProductsFromBroadcastCompany() {
        Product padding = fixtures.product(90_000, 5);
        Product knit = fixtures.product(padding.companyId(), 39_000, 10);
        Broadcast broadcast = fixtures.liveBroadcast(START, padding, knit);

        assertThat(
                        jdbc.sql(
                                        """
                                        SELECT b.company_id = p.company_id
                                        FROM broadcasts b
                                        JOIN broadcast_products bp ON bp.broadcast_id = b.id
                                        JOIN products p ON p.id = bp.product_id
                                        WHERE b.id = :id
                                        """)
                                .param("id", broadcast.getId())
                                .query(Boolean.class)
                                .list())
                .containsExactly(true, true);
    }

    @Test
    @DisplayName("T-05 시험 방송에 서로 다른 기업의 상품을 섞을 수 없다")
    void rejectsMixedCompanies() {
        Product padding = fixtures.product(90_000, 5);
        Product other = fixtures.product(39_000, 10);

        assertThatThrownBy(() -> fixtures.liveBroadcast(START, padding, other))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("T-05 일어난 일이 방송을 시작한 뒤 지난 시간과 함께 남는다")
    void keepsBroadcastTime() {
        Product padding = fixtures.product(90_000, 5);
        Broadcast broadcast = fixtures.liveBroadcast(START, padding);

        events.started(broadcast, START);
        long first = events.productChanged(broadcast, padding.id(), START.plusSeconds(200));
        long second = events.productChanged(broadcast, padding.id(), START.plusSeconds(300));
        events.ended(broadcast, START.plusSeconds(1200));

        assertThat(rows(broadcast))
                .containsExactly(
                        new Row("STARTED", 0),
                        new Row("PRODUCT_CHANGED", 200_000),
                        new Row("PRODUCT_CHANGED", 300_000),
                        new Row("ENDED", 1_200_000));
        assertThat(second).isGreaterThan(first);
    }

    @Test
    @DisplayName("T-05 같은 브라우저가 여러 번 들어와도 한 줄만 남는다")
    void countsBrowserOnce() {
        Broadcast broadcast = fixtures.liveBroadcast(START);
        UUID phone = UUID.randomUUID();

        events.entered(broadcast, phone, null, START.plusSeconds(10));
        events.entered(broadcast, phone, null, START.plusSeconds(20));
        events.entered(broadcast, UUID.randomUUID(), null, START.plusSeconds(30));

        assertThat(rows(broadcast))
                .containsExactly(new Row("ENTERED", 10_000), new Row("ENTERED", 30_000));
    }

    @Test
    @DisplayName("T-05 이 방송에 없는 상품은 소개한 것으로 남지 않는다")
    void rejectsProductOfAnotherBroadcast() {
        Broadcast broadcast = fixtures.liveBroadcast(START);
        Product elsewhere = fixtures.product(90_000, 5);

        assertThatThrownBy(() -> events.productChanged(broadcast, elsewhere.id(), START))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(rows(broadcast)).isEmpty();
    }

    private List<Row> rows(Broadcast broadcast) {
        return jdbc.sql(
                        """
                        SELECT type, offset_ms FROM broadcast_events
                        WHERE broadcast_id = :id ORDER BY id
                        """)
                .param("id", broadcast.getId())
                .query(Row.class)
                .list();
    }
}
