package com.tcomuse.broadcast;

import com.tcomuse.global.response.PageInfo;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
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

    record EndedRows(List<EndedBroadcastResponse> rows, PageInfo pagination) {}

    EndedRows findEnded(
            Long before,
            String term,
            EndReason reason,
            AdminBroadcastService.Visibility visibility,
            boolean oldest,
            int size,
            Integer requested) {
        Instant now = Instant.now();
        // 방송 번호는 개설 순서다. 같은 시각에 끝난 방송도 누락되지 않게 종료 시각과 함께 비교한다.
        String order = oldest ? "ASC" : "DESC";
        String cursor =
                before == null
                        ? ""
                        : """
                        AND (b.ended_at,b.id) %s (SELECT ended_at,id FROM broadcasts WHERE id=:before AND status='ENDED')
                        """
                                .formatted(oldest ? ">" : "<");
        String scope =
                visibility == null
                        ? ""
                        : """
                        AND b.end_reason IN ('HOST','TIME_LIMIT') AND b.ended_at > :cutoff
                        AND b.replay_deleted_at IS NULL AND v.broadcast_id IS NOT NULL
                        AND (b.replay_hidden_at IS NOT NULL) = :hidden
                        """;
        String matching =
                """
                FROM broadcasts b
                LEFT JOIN broadcast_videos v ON v.broadcast_id = b.id
                WHERE b.status = 'ENDED' AND NOT b.trial
                  AND (:term = '' OR strpos(lower(b.title), lower(:term)) > 0 OR b.id::text = :number)
                  AND (:reason = '' OR b.end_reason = :reason)
                  %s %s
                """
                        .formatted(cursor, scope);
        var params =
                new MapSqlParameterSource()
                        .addValue("before", before)
                        .addValue("term", term)
                        .addValue("number", term.startsWith("#") ? term.substring(1) : term)
                        .addValue("reason", reason == null ? "" : reason.name())
                        .addValue("cutoff", Timestamp.from(now.minus(ReplayManagement.RETENTION)))
                        .addValue("hidden", visibility == AdminBroadcastService.Visibility.PRIVATE);
        PageInfo pagination =
                requested == null
                        ? null
                        : PageInfo.of(
                                requested,
                                size,
                                jdbc.sql("SELECT count(*) " + matching)
                                        .paramSource(params)
                                        .query(Long.class)
                                        .single());
        var rows =
                jdbc.sql(
                                """
                                SELECT b.*, i.note FROM (
                                    SELECT b.id, b.title, b.ended_at, b.end_reason,
                                           b.replay_deleted_at, b.replay_hidden_at, v.broadcast_id AS video_id
                                    %s
                                    ORDER BY b.ended_at %s, b.id %s
                                    LIMIT :limit OFFSET :offset
                                ) b
                                LEFT JOIN broadcast_incidents i ON i.broadcast_id = b.id
                                ORDER BY b.ended_at %s, b.id %s
                                """
                                        .formatted(matching, order, order, order, order))
                        .paramSource(
                                params.addValue("limit", size + 1)
                                        .addValue(
                                                "offset",
                                                pagination == null ? 0L : pagination.offset()))
                        .query((row, number) -> {
                            Instant end = row.getTimestamp("ended_at").toInstant();
                            EndReason endReason = EndReason.valueOf(row.getString("end_reason"));
                            Timestamp deleted = row.getTimestamp("replay_deleted_at");
                            var replay =
                                    row.getObject("video_id") == null
                                            ? ReplayManagement.NONE
                                            : ReplayManagement.of(
                                                    end,
                                                    endReason,
                                                    deleted == null ? null : deleted.toInstant(),
                                                    now);
                            return new EndedBroadcastResponse(
                                    row.getLong("id"),
                                    row.getString("title"),
                                    end,
                                    endReason,
                                    row.getString("note"),
                                    replay,
                                    replay == ReplayManagement.DELETABLE
                                            && row.getTimestamp("replay_hidden_at") != null);
                        })
                        .list();
        return new EndedRows(rows, pagination);
    }
}
