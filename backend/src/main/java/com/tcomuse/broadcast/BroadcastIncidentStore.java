package com.tcomuse.broadcast;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 운영자가 끝내며 적은 이유. 시청자가 읽는 답과 소식에는 넣지 않는다. */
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

    /** 이 회원이 진행하거나 맡긴 방송에 운영자가 적은 이유. 방송 번호로 찾는다. */
    Map<Long, String> findNotesFor(long memberId) {
        return jdbc
                .sql(
                        """
                        SELECT i.broadcast_id, i.note FROM broadcast_incidents i
                        JOIN broadcasts b ON b.id = i.broadcast_id
                        WHERE :member IN (b.host_id, b.company_id)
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
        Instant now = Instant.now();
        return jdbc.sql(
                        """
                        SELECT b.id, b.title, b.ended_at, b.end_reason, i.note,
                               b.replay_deleted_at, v.broadcast_id AS video_id
                        FROM broadcasts b
                        LEFT JOIN broadcast_incidents i ON i.broadcast_id = b.id
                        LEFT JOIN broadcast_videos v ON v.broadcast_id = b.id
                        WHERE b.status = 'ENDED'
                        ORDER BY b.ended_at DESC, b.id DESC
                        LIMIT :limit
                        """)
                .param("limit", limit)
                .query((row, number) -> {
                    Instant end = row.getTimestamp("ended_at").toInstant();
                    EndReason reason = EndReason.valueOf(row.getString("end_reason"));
                    Timestamp deleted = row.getTimestamp("replay_deleted_at");
                    var replay =
                            row.getObject("video_id") == null
                                    ? ReplayManagement.NONE
                                    : ReplayManagement.of(
                                            end,
                                            reason,
                                            deleted == null ? null : deleted.toInstant(),
                                            now);
                    return new EndedBroadcastResponse(
                            row.getLong("id"),
                            row.getString("title"),
                            end,
                            reason,
                            row.getString("note"),
                            replay);
                })
                .list();
    }
}
