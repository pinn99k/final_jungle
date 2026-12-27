package com.tcomuse.broadcast;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class BroadcastReportService {

    record Report(
            Long visitorCount,
            ViewingService.Peak peak,
            long orderCount,
            long salesAmount,
            EndReason endReason,
            List<Entry> timeline) {}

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
        return new Report(
                visitors == 0 ? null : visitors,
                viewing.peak(broadcast, visitors),
                orders,
                sales,
                broadcast.getEndReason(),
                timeline);
    }

    private List<Entry> timeline(long id) {
        // 주문에 담긴 상품이 여럿이어도 한 주문의 금액은 한 번만 나온다.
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
                        SELECT o.offset_ms, 'PURCHASED',
                               (SELECT string_agg(DISTINCT i.product_name, ', ' ORDER BY i.product_name)
                                FROM order_items i WHERE i.order_id = o.id),
                               o.total_amount, 2, o.id
                        FROM orders o WHERE o.broadcast_id = :id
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
