package com.tcomuse.broadcast;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class BroadcastReportService {

    record Report(Long visitorCount, long orderCount, long salesAmount, EndReason endReason) {}

    private final BroadcastRepository broadcasts;
    private final JdbcClient jdbc;

    BroadcastReportService(BroadcastRepository broadcasts, JdbcClient jdbc) {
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

        // 입장과 주문을 조인하면 서로의 건수만큼 중복된다. 입장 기록이 없으면 실제 인원을 알 수 없다.
        return jdbc.sql(
                        """
                        SELECT (SELECT NULLIF(count(*), 0) FROM broadcast_events
                                WHERE broadcast_id = :id AND type = 'ENTERED') AS visitors,
                               count(*) AS orders, coalesce(sum(total_amount), 0) AS sales
                        FROM orders WHERE broadcast_id = :id
                        """)
                .param("id", id)
                .query((rs, row) ->
                        new Report(
                                rs.getObject("visitors", Long.class),
                                rs.getLong("orders"),
                                rs.getLong("sales"),
                                broadcast.getEndReason()))
                .single();
    }
}
