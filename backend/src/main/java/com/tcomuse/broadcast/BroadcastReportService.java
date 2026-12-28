package com.tcomuse.broadcast;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
// 조회 중 주문이 추가돼도 상품별 금액과 전체 금액을 같은 시점에서 읽는다.
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
class BroadcastReportService {

    record Report(
            Long visitorCount,
            ViewingService.Point peak,
            List<ViewingService.Point> trend,
            Long averageWatchMs,
            long durationMs,
            long chatCount,
            List<ProductResult> products,
            long orderCount,
            long salesAmount,
            EndReason endReason,
            List<Entry> timeline) {}

    record ProductResult(
            String name,
            Long introducedMs,
            Long newVisitorCount,
            long buyerCount,
            long orderCount,
            long salesAmount) {}

    record Entry(long offsetMs, String type, String productName, Integer amount) {}

    private final BroadcastRepository broadcasts;
    private final JdbcClient jdbc;

    private final ViewingService viewing;

    BroadcastReportService(
            BroadcastRepository broadcasts, JdbcClient jdbc, ViewingService viewing) {
        this.viewing = viewing;
        this.broadcasts = broadcasts;
        this.jdbc = jdbc;
    }

    Report get(long id, CurrentMember me) {
        Optional<Broadcast> allowed =
                switch (me.role()) {
                    case COMPANY -> broadcasts.findByIdAndCompanyId(id, me.id());
                    case SHOWHOST -> broadcasts.findByIdAndHostId(id, me.id());
                    case ADMIN -> broadcasts.findById(id);
                    case BUYER -> throw new BusinessException(ErrorCode.FORBIDDEN);
                };
        Broadcast broadcast =
                allowed.orElseThrow(
                        () -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."));
        if (broadcast.getStatus() != BroadcastStatus.ENDED) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "방송이 끝나면 리포트를 볼 수 있어요.");
        }

        // 조회 도중 주문이 들어와도 숫자와 목록이 일치하도록 같은 결과에서 센다.
        List<Entry> timeline = timeline(id);
        long visitors = 0;
        long orders = 0;
        long sales = 0;
        for (Entry entry : timeline) {
            switch (entry.type()) {
                case "ENTERED" -> visitors++;
                case "PURCHASED" -> {
                    orders++;
                    sales += entry.amount();
                }
            }
        }
        var audience = viewing.audience(broadcast, visitors);
        long duration = broadcast.offsetMsAt(broadcast.getEndedAt());
        long chats =
                jdbc.sql("SELECT count(*) FROM chat_messages WHERE broadcast_id = :id")
                        .param("id", id)
                        .query(Long.class)
                        .single();
        return new Report(
                visitors == 0 ? null : visitors,
                audience.peak(),
                audience.trend(),
                audience.averageWatchMs(),
                duration,
                chats,
                products(id, duration, visitors > 0),
                orders,
                sales,
                broadcast.getEndReason(),
                timeline);
    }

    private List<ProductResult> products(long id, long duration, boolean hasEntries) {
        // 상품 번호가 빈 설명 종료도 다음 경계다. 소개 시간, 첫 입장, 주문은 따로 합쳐 곱집계를 막는다.
        return jdbc.sql(
                        """
                        WITH segments AS (
                            SELECT product_id, offset_ms,
                                lead(offset_ms, 1, :duration) OVER (ORDER BY offset_ms, id) AS until_ms
                            FROM broadcast_events
                            WHERE broadcast_id = :id AND type = 'PRODUCT_CHANGED' AND offset_ms <= :duration
                        ), introductions AS (
                            SELECT product_id, sum(until_ms - offset_ms)::bigint AS introduced_ms
                            FROM segments GROUP BY product_id
                        ), arrivals AS (
                            SELECT s.product_id, count(*) AS visitors
                            FROM segments s
                            JOIN broadcast_events e ON e.broadcast_id = :id AND e.type = 'ENTERED'
                                AND e.offset_ms >= s.offset_ms AND e.offset_ms < s.until_ms
                            WHERE s.product_id IS NOT NULL
                            GROUP BY s.product_id
                        ), sales AS (
                            SELECT opt.product_id, count(DISTINCT o.buyer_id) AS buyers,
                                count(DISTINCT o.id) AS orders,
                                sum(i.unit_price::bigint * (i.quantity - i.canceled_quantity)) AS amount
                            FROM order_items i
                            JOIN orders o ON o.id = i.order_id
                            JOIN product_options opt ON opt.id = i.option_id
                            WHERE i.broadcast_id = :id AND i.canceled_quantity < i.quantity
                            GROUP BY opt.product_id
                        )
                        SELECT p.name, t.introduced_ms,
                               CASE WHEN :hasEntries AND t.introduced_ms IS NOT NULL
                                    THEN coalesce(a.visitors, 0) END AS new_visitors,
                               coalesce(s.buyers, 0) AS buyers, coalesce(s.orders, 0) AS orders,
                               coalesce(s.amount, 0) AS amount
                        FROM broadcast_products b
                        JOIN products p ON p.id = b.product_id
                        LEFT JOIN introductions t ON t.product_id = b.product_id
                        LEFT JOIN arrivals a ON a.product_id = b.product_id
                        LEFT JOIN sales s ON s.product_id = b.product_id
                        WHERE b.broadcast_id = :id ORDER BY b.position
                        """)
                .param("id", id)
                .param("duration", duration)
                .param("hasEntries", hasEntries)
                .query((rs, row) ->
                        new ProductResult(
                                rs.getString("name"),
                                rs.getObject("introduced_ms", Long.class),
                                rs.getObject("new_visitors", Long.class),
                                rs.getLong("buyers"),
                                rs.getLong("orders"),
                                rs.getLong("amount")))
                .list();
    }

    private List<Entry> timeline(long id) {
        // 한 주문에 상품이 여럿이어도 한 줄로 나온다. 다른 방송의 상품도 함께 샀으면 이 방송의 것만 센다.
        return jdbc.sql(
                        """
                        SELECT e.offset_ms, e.type, p.name AS product_name, NULL AS amount,
                               CASE e.type WHEN 'STARTED' THEN 0 WHEN 'ENDED' THEN 3 ELSE 1 END AS priority,
                               e.id
                        FROM broadcast_events e
                        LEFT JOIN products p ON p.id = e.product_id
                        WHERE e.broadcast_id = :id
                          AND e.type IN ('STARTED', 'ENTERED', 'PRODUCT_CHANGED', 'CHAT_BLOCKED', 'ENDED')
                        UNION ALL
                        SELECT min(i.offset_ms), 'PURCHASED',
                               string_agg(DISTINCT i.product_name, ', ' ORDER BY i.product_name),
                               sum(i.unit_price * (i.quantity - i.canceled_quantity))::int, 2, i.order_id
                        FROM order_items i
                        WHERE i.broadcast_id = :id AND i.canceled_quantity < i.quantity
                        GROUP BY i.order_id
                        ORDER BY offset_ms, priority, id
                        """)
                .param("id", id)
                .query((rs, row) ->
                        new Entry(
                                rs.getLong("offset_ms"),
                                rs.getString("type"),
                                rs.getString("product_name"),
                                rs.getObject("amount", Integer.class)))
                .list();
    }
}
