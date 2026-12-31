package com.tcomuse.broadcast;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class LiveMetricsService {
    record Metrics(long viewerCount, long likeCount, long orderCount, long salesAmount) {}

    private final BroadcastRepository broadcasts;
    private final JdbcClient jdbc;

    LiveMetricsService(BroadcastRepository broadcasts, JdbcClient jdbc) {
        this.broadcasts = broadcasts;
        this.jdbc = jdbc;
    }

    // 끝난 직후의 주문이 방송 중 수치에 섞이지 않게 상태와 실적을 같은 시점에서 읽는다.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    Metrics get(long id, CurrentMember me) {
        Optional<Broadcast> allowed =
                switch (me.role()) {
                    case COMPANY -> broadcasts.findByIdAndCompanyId(id, me.id());
                    case SHOWHOST -> broadcasts.findByIdAndHostId(id, me.id());
                    case ADMIN, BUYER -> throw new BusinessException(ErrorCode.FORBIDDEN);
                };
        allowed.orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."))
                .requireLive();

        // 각 표에서 따로 세어 탭 수나 좋아요 수만큼 주문이 반복되지 않게 한다.
        return jdbc.sql(
                        """
                        SELECT (SELECT count(DISTINCT visitor_id) FROM viewing_intervals
                                WHERE broadcast_id = :id AND left_at IS NULL
                                  AND last_seen_at >= now() - :grace * interval '1 second') AS viewers,
                               (SELECT count(*) FROM broadcast_likes WHERE broadcast_id = :id) AS likes,
                               count(DISTINCT i.order_id) AS orders,
                               coalesce(sum(i.unit_price::bigint * (i.quantity - i.canceled_quantity)), 0)
                                   AS sales
                        FROM order_items i
                        JOIN orders o ON o.id = i.order_id AND o.status = 'PAID'
                        WHERE i.broadcast_id = :id AND i.canceled_quantity < i.quantity
                        """)
                .param("id", id)
                .param("grace", ViewingService.GRACE.toSeconds())
                .query((rs, row) ->
                        new Metrics(
                                rs.getLong("viewers"),
                                rs.getLong("likes"),
                                rs.getLong("orders"),
                                rs.getLong("sales")))
                .single();
    }
}
