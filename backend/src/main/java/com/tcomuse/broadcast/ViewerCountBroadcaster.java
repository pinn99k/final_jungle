package com.tcomuse.broadcast;

import com.tcomuse.global.realtime.RealtimeMessage;
import com.tcomuse.global.realtime.RealtimePublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class ViewerCountBroadcaster {
    private static final Logger log = LoggerFactory.getLogger(ViewerCountBroadcaster.class);
    private final JdbcClient jdbc;
    private final RealtimePublisher publisher;

    ViewerCountBroadcaster(JdbcClient jdbc, RealtimePublisher publisher) {
        this.jdbc = jdbc;
        this.publisher = publisher;
    }

    record Audience(long broadcastId, long viewers) {}

    record Count(long count) {}

    // 새로 들어오거나 재연결한 사람도 다음 집계에서 받도록 0명과 변동 없는 방송도 보낸다.
    @Scheduled(fixedDelay = 5_000, scheduler = "viewerCountScheduler")
    void publish() {
        var rows =
                jdbc.sql(
                                """
                                SELECT b.id AS broadcast_id, count(DISTINCT v.visitor_id) AS viewers
                                FROM broadcasts b LEFT JOIN viewing_intervals v ON v.broadcast_id = b.id
                                    AND v.left_at IS NULL
                                    AND v.last_seen_at >= now() - :grace * interval '1 second'
                                WHERE b.status = 'LIVE'
                                GROUP BY b.id
                                """)
                        .param("grace", ViewingService.GRACE.toSeconds())
                        .query(Audience.class)
                        .list();
        for (var row : rows) {
            try {
                publisher.toBroadcast(
                        new RealtimeMessage(
                                "VIEWER_COUNT", row.broadcastId(), new Count(row.viewers())));
            } catch (RuntimeException failure) {
                log.error("시청자 수 전송 실패: broadcastId={}", row.broadcastId(), failure);
            }
        }
    }
}
