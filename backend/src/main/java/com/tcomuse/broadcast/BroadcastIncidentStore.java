package com.tcomuse.broadcast;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 운영자가 끝내며 적은 이유나 방송을 끝나게 한 욕설. 시청자가 읽는 답과 소식에는 넣지 않는다. */
@Repository
class BroadcastIncidentStore {

    private final JdbcClient jdbc;

    BroadcastIncidentStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void add(long broadcastId, long operatorId, String note, Instant at) {
        jdbc.sql(
                        """
                        INSERT INTO broadcast_incidents (broadcast_id, operator_id, note, created_at)
                        VALUES (:broadcast, :operator, :note, :at)
                        """)
                .param("broadcast", broadcastId)
                .param("operator", operatorId)
                .param("note", note)
                .param("at", Timestamp.from(at))
                .update();
    }

    void addProfanity(long broadcastId, String word, Instant spokenAt, Instant at) {
        jdbc.sql(
                        """
                        INSERT INTO broadcast_incidents
                            (broadcast_id, matched_word, spoken_at, created_at)
                        VALUES (:broadcast, :word, :spokenAt, :at)
                        """)
                .param("broadcast", broadcastId)
                .param("word", word)
                .param("spokenAt", Timestamp.from(spokenAt))
                .param("at", Timestamp.from(at))
                .update();
    }

    /** 이 회원이 진행하거나 맡긴 방송에 운영자가 적은 이유. 방송 번호로 찾는다. */
    Map<Long, String> findNotesFor(long memberId) {
        return jdbc
                .sql(
                        """
                        SELECT i.broadcast_id, i.note FROM broadcast_incidents i
                        JOIN broadcasts b ON b.id = i.broadcast_id
                        WHERE :member IN (b.host_id, b.company_id) AND i.note IS NOT NULL
                        """)
                .param("member", memberId)
                .query((row, number) ->
                        Map.entry(row.getLong("broadcast_id"), row.getString("note")))
                .list()
                .stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /** 누가 끝냈든 최근에 끝난 방송이 앞에 온다. */
    List<EndedBroadcastResponse> findRecentlyEnded(int limit) {
        return jdbc.sql(
                        """
                        SELECT b.id, b.title, b.ended_at, b.end_reason,
                               i.note, i.matched_word, i.spoken_at
                        FROM broadcasts b
                        LEFT JOIN broadcast_incidents i ON i.broadcast_id = b.id
                        WHERE b.status = 'ENDED'
                        ORDER BY b.ended_at DESC, b.id DESC
                        LIMIT :limit
                        """)
                .param("limit", limit)
                .query((row, number) ->
                        new EndedBroadcastResponse(
                                row.getLong("id"),
                                row.getString("title"),
                                row.getTimestamp("ended_at").toInstant(),
                                EndReason.valueOf(row.getString("end_reason")),
                                row.getString("note"),
                                row.getString("matched_word"),
                                Optional.ofNullable(row.getTimestamp("spoken_at"))
                                        .map(Timestamp::toInstant)
                                        .orElse(null)))
                .list();
    }
}
