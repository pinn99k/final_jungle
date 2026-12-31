package com.tcomuse.broadcast;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 쇼호스트가 한 위험한 말. 걸린 말만 적고 그 앞뒤에 한 말은 적지 않는다. */
@Repository
class SpeechWarningStore {

    private final JdbcClient jdbc;

    SpeechWarningStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 아직 풀리지 않은 같은 말이 있으면 {@code false}다. */
    boolean add(long broadcastId, WarningKind kind, String word, Instant spokenAt) {
        return jdbc.sql(
                                """
                                INSERT INTO speech_warnings (broadcast_id, kind, word, spoken_at)
                                VALUES (:broadcast, :kind, :word, :spokenAt)
                                ON CONFLICT (broadcast_id, kind, word) WHERE released_at IS NULL
                                DO NOTHING
                                """)
                        .param("broadcast", broadcastId)
                        .param("kind", kind.name())
                        .param("word", word)
                        .param("spokenAt", Timestamp.from(spokenAt))
                        .update()
                > 0;
    }

    /** 푼 줄의 수. */
    int release(long broadcastId, List<Long> ids, ReleasedBy by, Instant at) {
        if (ids.isEmpty()) {
            return 0;
        }
        return jdbc.sql(
                        """
                        UPDATE speech_warnings SET released_at = :at, released_by = :by
                        WHERE broadcast_id = :broadcast AND id IN (:ids) AND released_at IS NULL
                        """)
                .param("at", Timestamp.from(at))
                .param("by", by.name())
                .param("broadcast", broadcastId)
                .param("ids", ids)
                .update();
    }

    List<SpeechWarnings.Open> findOpen(long broadcastId) {
        return jdbc.sql(
                        """
                        SELECT id, kind, word, spoken_at FROM speech_warnings
                        WHERE broadcast_id = :broadcast AND released_at IS NULL ORDER BY id
                        """)
                .param("broadcast", broadcastId)
                .query((row, number) -> {
                    WarningKind kind = WarningKind.valueOf(row.getString("kind"));
                    return new SpeechWarnings.Open(
                            row.getLong("id"),
                            kind,
                            row.getString("word"),
                            kind.reason,
                            kind.advice,
                            row.getTimestamp("spoken_at").toInstant());
                })
                .list();
    }

    /** 걸리거나 풀릴 때마다 커지는 수. */
    long version(long broadcastId) {
        return jdbc.sql(
                        """
                        SELECT count(*) + count(released_at) FROM speech_warnings
                        WHERE broadcast_id = :broadcast
                        """)
                .param("broadcast", broadcastId)
                .query(Long.class)
                .single();
    }

    /** 운영 화면에 나오는 방송(방송 중인 것과 최근에 끝난 것)에서 걸린 말 모두. */
    List<SpeechWarningRecord> findRecords(int endedLimit) {
        return jdbc.sql(
                        """
                        SELECT w.broadcast_id, w.kind, w.word, w.spoken_at, w.released_at, w.released_by
                        FROM speech_warnings w
                        WHERE w.broadcast_id IN (SELECT id FROM broadcasts WHERE status = 'LIVE')
                           OR w.broadcast_id IN (
                               SELECT id FROM broadcasts WHERE status = 'ENDED'
                               ORDER BY ended_at DESC, id DESC LIMIT :limit)
                        ORDER BY w.id
                        """)
                .param("limit", endedLimit)
                .query(SpeechWarningStore::readRecord)
                .list();
    }

    /** 이전 방송을 펼쳤을 때도 해당 페이지의 걸린 말을 한 번에 읽는다. */
    List<SpeechWarningRecord> findForBroadcasts(List<Long> ids) {
        if (ids.isEmpty()) return List.of();
        return jdbc.sql(
                        """
                        SELECT broadcast_id, kind, word, spoken_at, released_at, released_by
                        FROM speech_warnings WHERE broadcast_id IN (:ids) ORDER BY id
                        """)
                .param("ids", ids)
                .query(SpeechWarningStore::readRecord)
                .list();
    }

    private static SpeechWarningRecord readRecord(java.sql.ResultSet row, int index)
            throws java.sql.SQLException {
        return new SpeechWarningRecord(
                row.getLong("broadcast_id"),
                WarningKind.valueOf(row.getString("kind")),
                row.getString("word"),
                row.getTimestamp("spoken_at").toInstant(),
                Optional.ofNullable(row.getTimestamp("released_at"))
                        .map(Timestamp::toInstant)
                        .orElse(null),
                Optional.ofNullable(row.getString("released_by"))
                        .map(ReleasedBy::valueOf)
                        .orElse(null));
    }
}
