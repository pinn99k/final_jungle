package com.tcomuse.broadcast;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 마지막 결과는 목차와 함께 커밋한다. 실행 중 표시는 서버 재시작과 함께 사라져야 한다. */
@Component
class TimelineProgress {
    record Analysis(long offsetMs, Long productId, List<String> topics, String action) {}

    record Snapshot(Analysis last, long eventId, long since) {}

    private static final String CLEAR =
            """
            UPDATE timeline_settings SET last_from_ms=NULL,last_offset_ms=NULL,last_product_id=NULL,
              last_topics='{}',last_action=NULL,last_event_id=NULL,last_since_ms=NULL,last_expires_at=NULL
            """;
    private final JdbcClient jdbc;
    private final Map<Long, UUID> running = new ConcurrentHashMap<>();

    TimelineProgress(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Snapshot read(long id) {
        return jdbc.sql(
                        """
                        SELECT last_offset_ms,last_product_id,last_topics,last_action,last_event_id,last_since_ms
                        FROM timeline_settings WHERE broadcast_id=:id AND last_expires_at>now()
                        """)
                .param("id", id)
                .query((row, num) ->
                        new Snapshot(
                                new Analysis(
                                        row.getLong("last_offset_ms"),
                                        row.getObject("last_product_id", Long.class),
                                        List.of((String[]) row.getArray("last_topics").getArray()),
                                        row.getString("last_action")),
                                row.getLong("last_event_id"),
                                row.getLong("last_since_ms")))
                .optional()
                .orElse(null);
    }

    boolean analyzing(long id, UUID revision) {
        return revision.equals(running.get(id));
    }

    void started(TimelineJobs.Job job) {
        afterCommit(() -> running.put(job.id(), job.revision()));
    }

    void discarded(TimelineJobs.Job job) {
        afterCommit(() -> running.remove(job.id(), job.revision()));
    }

    private static void afterCommit(Runnable update) {
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        update.run();
                    }
                });
    }

    void finished(
            TimelineJobs.Job job, Analysis last, long eventId, long since, Instant startedAt) {
        long from = job.lines().getFirst().offsetMs();
        var expires = startedAt.plusMillis(from).plus(7, ChronoUnit.DAYS);
        jdbc.sql(
                        """
                        UPDATE timeline_settings SET last_from_ms=:first,last_offset_ms=:last,
                          last_product_id=:product,last_topics=:topics,last_action=:action,
                          last_event_id=:event,last_since_ms=:since,last_expires_at=:expires
                        WHERE broadcast_id=:id AND revision=:revision
                        """)
                .param("id", job.id())
                .param("revision", job.revision())
                .param("first", from)
                .param("last", last.offsetMs())
                .param("product", last.productId())
                .param("topics", last.topics().toArray(String[]::new))
                .param("action", last.action())
                .param("event", eventId)
                .param("since", since)
                .param("expires", Timestamp.from(expires))
                .update();
    }

    void exclude(long id, long start, long end) {
        jdbc.sql(CLEAR + " WHERE broadcast_id=:id AND last_from_ms<:end AND last_offset_ms>=:start")
                .param("id", id)
                .param("start", start)
                .param("end", end)
                .update();
    }

    void purge() {
        jdbc.sql(CLEAR + " WHERE last_expires_at<=now()").update();
    }
}
