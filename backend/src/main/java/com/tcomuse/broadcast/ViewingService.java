package com.tcomuse.broadcast;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ViewingService {
    private static final Duration GRACE = Duration.ofSeconds(10);
    private final BroadcastRepository broadcasts;
    private final BroadcastEventStore events;
    private final JdbcClient jdbc;

    ViewingService(BroadcastRepository broadcasts, BroadcastEventStore events, JdbcClient jdbc) {
        this.broadcasts = broadcasts;
        this.events = events;
        this.jdbc = jdbc;
    }

    private record Interval(long id, Instant lastSeen, boolean closed) {}

    @Transactional
    public void signal(long id, UUID visitor, UUID playback, boolean watching) {
        // 종료와 마지막 신호의 순서가 바뀌면 이미 끝난 리포트의 숫자가 달라진다.
        Broadcast broadcast =
                broadcasts
                        .findWithLockById(id)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."));
        broadcast.requireLive();
        Instant now = Instant.now();
        Interval previous =
                jdbc.sql(
                                """
                                SELECT id, last_seen_at, left_at IS NOT NULL AS closed FROM viewing_intervals
                                WHERE broadcast_id = :id AND visitor_id = :visitor AND playback_id = :playback
                                ORDER BY id DESC LIMIT 1
                                """)
                        .param("id", id)
                        .param("visitor", visitor)
                        .param("playback", playback)
                        .query((rs, row) ->
                                new Interval(
                                        rs.getLong("id"),
                                        rs.getTimestamp("last_seen_at").toInstant(),
                                        rs.getBoolean("closed")))
                        .optional()
                        .orElse(null);
        if (previous != null) {
            if (previous.closed()) return;
            Instant expires = previous.lastSeen().plus(GRACE);
            if (now.isBefore(previous.lastSeen())) now = previous.lastSeen();
            if (!watching || now.isAfter(expires)) {
                jdbc.sql("UPDATE viewing_intervals SET left_at = :at WHERE id = :id")
                        .param("at", Timestamp.from(now.isAfter(expires) ? expires : now))
                        .param("id", previous.id())
                        .update();
                if (!watching) return;
            } else {
                jdbc.sql("UPDATE viewing_intervals SET last_seen_at = :at WHERE id = :id")
                        .param("at", Timestamp.from(now))
                        .param("id", previous.id())
                        .update();
                return;
            }
        }

        // 퇴장이 먼저 도착해도 뒤늦은 재생 신호가 같은 재생을 다시 열지 못하게 한다.
        jdbc.sql(
                        """
                        INSERT INTO viewing_intervals (broadcast_id, visitor_id, playback_id, started_at, last_seen_at, left_at)
                        VALUES (:id, :visitor, :playback, :at, :at, CASE WHEN :watching THEN NULL ELSE CAST(:at AS timestamptz) END)
                        """)
                .param("id", id)
                .param("visitor", visitor)
                .param("playback", playback)
                .param("at", Timestamp.from(now))
                .param("watching", watching)
                .update();
        if (watching) events.entered(broadcast, visitor, null, now);
    }

    record Point(int count, long offsetMs) {}

    record Audience(Point peak, List<Point> trend, Long averageWatchMs) {}

    Audience audience(Broadcast broadcast, long visitors) {
        Audience missing = new Audience(null, List.of(), null);
        if (visitors == 0) return missing;
        // 같은 브라우저에서 겹치는 탭을 하나의 시간 구간으로 합친 뒤 경계에서만 인원을 바꾼다.
        var changes = new TreeMap<Long, Integer>();
        int recorded =
                jdbc.sql(
                                """
                                SELECT visitor_id, lower(span) AS entered, upper(span) AS exited
                                FROM (
                                    SELECT visitor_id, unnest(range_agg(tstzrange(started_at,
                                        LEAST(COALESCE(left_at, last_seen_at + :seconds * interval '1 second'), :end), '[)'))) AS span
                                    FROM viewing_intervals
                                    WHERE broadcast_id = :id AND started_at < :end
                                    GROUP BY visitor_id
                                ) AS merged
                                """)
                        .param("id", broadcast.getId())
                        .param("seconds", GRACE.toSeconds())
                        .param("end", Timestamp.from(broadcast.getEndedAt()))
                        .query(rs -> {
                            var viewers = new HashSet<UUID>();
                            while (rs.next()) {
                                viewers.add(rs.getObject("visitor_id", UUID.class));
                                long start =
                                        broadcast.offsetMsAt(
                                                rs.getTimestamp("entered").toInstant());
                                long end =
                                        broadcast.offsetMsAt(rs.getTimestamp("exited").toInstant());
                                changes.merge(start, 1, Integer::sum);
                                changes.merge(end, -1, Integer::sum);
                            }
                            return viewers.size();
                        });
        if (recorded != visitors) return missing;
        int current = 0;
        long previous = 0;
        long watchMs = 0;
        Point peak = null;
        var trend = new ArrayList<Point>();
        for (var change : changes.entrySet()) {
            if (change.getValue() == 0) continue;
            long offset = change.getKey();
            watchMs += current * (offset - previous);
            previous = offset;
            current += change.getValue();
            Point point = new Point(current, offset);
            trend.add(point);
            if (peak == null || current > peak.count()) peak = point;
        }
        return peak == null ? missing : new Audience(peak, trend, watchMs / visitors);
    }
}
